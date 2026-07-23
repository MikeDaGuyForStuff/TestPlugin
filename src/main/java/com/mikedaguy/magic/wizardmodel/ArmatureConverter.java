package com.mikedaguy.magic.wizardmodel;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Rewrites Blockbench "armature" rigs inside .bbmodel files into the plain group/bone
 * structure BetterModel understands, in place, so models rigged with Blockbench's newer
 * armature+bone tool import correctly instead of having those bones silently skipped.
 *
 * Background: BetterModel's parser knows the element types cube/mesh/locator/camera/
 * null_object only. Blockbench's armature tool saves two additional element types -
 * "armature" (the wrapper) and "armature_bone" (each bone, e.g. an "ri_staff" item bone) -
 * which BetterModel treats as unsupported and drops. This converter turns each of those
 * elements into an ordinary group with the same uuid (so every reference stays valid),
 * appends it to the file's "groups" array, and splices a matching node into the "outliner"
 * tree where the armature was referenced (or at the root if it wasn't referenced at all).
 *
 * Pure JSON manipulation via Gson - deliberately no BetterModel API imports, so this class
 * is safe to load even when BetterModel isn't installed. The original file is kept next to
 * the converted one as "<name>.bbmodel.bak".
 */
public final class ArmatureConverter {

    private static final Gson GSON = new Gson();

    private ArmatureConverter() {
    }

    /**
     * Converts every .bbmodel in the folder that contains armature elements. Returns the
     * number of files that were actually rewritten.
     */
    public static int convertFolder(File modelsFolder, Logger logger) {
        File[] files = modelsFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(".bbmodel"));
        if (files == null) return 0;

        int converted = 0;
        for (File file : files) {
            try {
                if (convertFile(file)) {
                    converted++;
                    logger.info("Converted Blockbench armature bones in " + file.getName()
                            + " to BetterModel-compatible groups (original kept as " + file.getName() + ".bak).");
                }
            } catch (Exception e) {
                logger.warning("Failed to convert armatures in " + file.getName() + ": " + e.getMessage());
            }
        }
        return converted;
    }

    /**
     * Returns true if the file contained armature elements and was rewritten.
     */
    public static boolean convertFile(File file) throws IOException {
        JsonObject root;
        try (var reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        }
        if (!root.has("elements") || !root.get("elements").isJsonArray()) return false;

        // Pull armature/armature_bone elements out of the elements array, keyed by uuid.
        JsonArray elements = root.getAsJsonArray("elements");
        Map<String, JsonObject> convertedByUuid = new LinkedHashMap<>();
        JsonArray keptElements = new JsonArray();
        for (JsonElement element : elements) {
            JsonObject obj = element.isJsonObject() ? element.getAsJsonObject() : null;
            String type = obj != null && obj.has("type") ? obj.get("type").getAsString() : null;
            if ("armature".equals(type) || "armature_bone".equals(type)) {
                convertedByUuid.put(obj.get("uuid").getAsString(), obj);
            } else {
                keptElements.add(element);
            }
        }
        boolean changed = !convertedByUuid.isEmpty();
        if (changed) {
            root.add("elements", keptElements);
        }

        // Append a group definition per converted element, reusing an existing group entry
        // as the field template when one exists so the file matches its own format's shape.
        // Replace (never duplicate) any group that already exists with the same uuid - a
        // model that round-trips through Blockbench and this converter repeatedly can
        // otherwise accumulate copies, and two bones sharing a name crash BetterModel's
        // tracker creation with "Duplicate key".
        JsonArray existingGroups = root.has("groups") && root.get("groups").isJsonArray()
                ? root.getAsJsonArray("groups") : new JsonArray();
        if (changed) {
            JsonObject template = existingGroups.size() > 0 && existingGroups.get(0).isJsonObject()
                    ? existingGroups.get(0).getAsJsonObject() : null;
            JsonArray groups = new JsonArray();
            for (JsonElement group : existingGroups) {
                String uuid = group.isJsonObject() && group.getAsJsonObject().has("uuid")
                        ? group.getAsJsonObject().get("uuid").getAsString() : null;
                if (uuid == null || !convertedByUuid.containsKey(uuid)) {
                    groups.add(group);
                }
            }
            for (Map.Entry<String, JsonObject> entry : convertedByUuid.entrySet()) {
                groups.add(buildGroup(entry.getValue(), template));
            }
            root.add("groups", groups);

            // Splice outliner nodes in where the converted elements were referenced as plain
            // uuid strings; anything never referenced gets appended at the root so it isn't lost.
            JsonArray outliner = root.has("outliner") && root.get("outliner").isJsonArray()
                    ? root.getAsJsonArray("outliner") : new JsonArray();
            Set<String> placed = new HashSet<>();
            outliner = rewriteOutliner(outliner, convertedByUuid, placed);
            for (String uuid : convertedByUuid.keySet()) {
                if (!placed.contains(uuid) && !isChildOfConverted(uuid, convertedByUuid)) {
                    outliner.add(buildOutlinerNode(uuid, convertedByUuid, placed));
                }
            }
            root.add("outliner", outliner);
        }

        // Always-on repair pass, even when there was nothing to convert: a file that
        // round-trips between Blockbench and this converter can end up with the same uuid
        // referenced twice in the outliner (or the same group defined twice), which
        // BetterModel imports as two bones with one name and then crashes tracker creation
        // with "Duplicate key". Keep first occurrence, splice children of dropped nodes up.
        changed |= dedupGroups(root);
        changed |= dedupOutlinerTree(root);

        if (!changed) return false;

        Files.copy(file.toPath(), new File(file.getParentFile(), file.getName() + ".bak").toPath(),
                StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(file.toPath(), GSON.toJson(root), StandardCharsets.UTF_8);
        return true;
    }

    private static boolean dedupGroups(JsonObject root) {
        if (!root.has("groups") || !root.get("groups").isJsonArray()) return false;
        JsonArray groups = root.getAsJsonArray("groups");
        JsonArray deduped = new JsonArray();
        Set<String> seen = new HashSet<>();
        boolean changed = false;
        for (JsonElement group : groups) {
            String uuid = group.isJsonObject() && group.getAsJsonObject().has("uuid")
                    ? group.getAsJsonObject().get("uuid").getAsString() : null;
            if (uuid != null && !seen.add(uuid)) {
                changed = true;
                continue;
            }
            deduped.add(group);
        }
        if (changed) {
            root.add("groups", deduped);
        }
        return changed;
    }

    private static boolean dedupOutlinerTree(JsonObject root) {
        if (!root.has("outliner") || !root.get("outliner").isJsonArray()) return false;
        boolean[] changed = {false};
        root.add("outliner", dedupOutlinerNodes(root.getAsJsonArray("outliner"), new HashSet<>(), changed));
        return changed[0];
    }

    private static JsonArray dedupOutlinerNodes(JsonArray nodes, Set<String> seen, boolean[] changed) {
        JsonArray result = new JsonArray();
        for (JsonElement node : nodes) {
            if (node.isJsonPrimitive()) {
                if (seen.add(node.getAsString())) {
                    result.add(node);
                } else {
                    changed[0] = true;
                }
            } else if (node.isJsonObject()) {
                JsonObject obj = node.getAsJsonObject();
                String uuid = obj.has("uuid") ? obj.get("uuid").getAsString() : null;
                JsonArray children = obj.has("children") && obj.get("children").isJsonArray()
                        ? dedupOutlinerNodes(obj.getAsJsonArray("children"), seen, changed)
                        : null;
                if (uuid != null && !seen.add(uuid)) {
                    // Duplicate node: drop it but keep its surviving children in place.
                    changed[0] = true;
                    if (children != null) {
                        children.forEach(result::add);
                    }
                    continue;
                }
                if (children != null) {
                    obj.add("children", children);
                }
                result.add(obj);
            } else {
                result.add(node);
            }
        }
        return result;
    }

    private static JsonObject buildGroup(JsonObject element, JsonObject template) {
        JsonObject group = template != null ? template.deepCopy() : new JsonObject();
        group.addProperty("name", element.get("name").getAsString());
        group.addProperty("uuid", element.get("uuid").getAsString());
        group.add("origin", element.has("origin") ? element.get("origin") : zeroTriple());
        group.add("rotation", element.has("rotation") ? element.get("rotation") : zeroTriple());
        group.add("children", element.has("children") ? element.get("children") : new JsonArray());
        group.addProperty("export", true);
        group.addProperty("locked", false);
        group.addProperty("visibility", true);
        group.addProperty("selected", false);
        if (template == null) {
            group.addProperty("color", 0);
            group.addProperty("autouv", 0);
            group.addProperty("shade", true);
            group.addProperty("mirror_uv", false);
            group.addProperty("reset", false);
            group.addProperty("isOpen", false);
        }
        return group;
    }

    private static JsonArray zeroTriple() {
        JsonArray arr = new JsonArray();
        arr.add(0);
        arr.add(0);
        arr.add(0);
        return arr;
    }

    /**
     * Walks an outliner children array, replacing plain uuid-string references to converted
     * elements with proper group nodes and recursing into existing group nodes.
     */
    private static JsonArray rewriteOutliner(JsonArray nodes, Map<String, JsonObject> convertedByUuid,
                                              Set<String> placed) {
        JsonArray result = new JsonArray();
        for (JsonElement node : nodes) {
            if (node.isJsonPrimitive() && convertedByUuid.containsKey(node.getAsString())) {
                // Repeat reference to a converted uuid (a file that round-tripped through
                // Blockbench and this converter can hold both a string ref and an object
                // node for the same armature): keep only the first - a second one becomes
                // a second bone with the same name and crashes BetterModel.
                if (!placed.contains(node.getAsString())) {
                    result.add(buildOutlinerNode(node.getAsString(), convertedByUuid, placed));
                }
            } else if (node.isJsonObject()) {
                JsonObject obj = node.getAsJsonObject();
                String uuid = obj.has("uuid") ? obj.get("uuid").getAsString() : null;
                JsonArray children = obj.has("children") && obj.get("children").isJsonArray()
                        ? rewriteOutliner(obj.getAsJsonArray("children"), convertedByUuid, placed)
                        : null;
                if (uuid != null && convertedByUuid.containsKey(uuid) && placed.contains(uuid)) {
                    // Duplicate object node for an already-placed converted uuid: drop the
                    // node itself but splice its surviving children up so nothing is lost.
                    if (children != null) {
                        children.forEach(result::add);
                    }
                    continue;
                }
                if (uuid != null && convertedByUuid.containsKey(uuid)) {
                    placed.add(uuid);
                }
                if (children != null) {
                    obj.add("children", children);
                }
                result.add(obj);
            } else {
                result.add(node);
            }
        }
        return result;
    }

    private static JsonObject buildOutlinerNode(String uuid, Map<String, JsonObject> convertedByUuid,
                                                 Set<String> placed) {
        placed.add(uuid);
        JsonObject node = new JsonObject();
        node.addProperty("uuid", uuid);
        node.addProperty("isOpen", false);
        JsonArray children = new JsonArray();
        JsonObject element = convertedByUuid.get(uuid);
        if (element.has("children") && element.get("children").isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray("children")) {
                String childUuid = child.isJsonPrimitive() ? child.getAsString() : null;
                if (childUuid != null && convertedByUuid.containsKey(childUuid)) {
                    if (!placed.contains(childUuid)) {
                        children.add(buildOutlinerNode(childUuid, convertedByUuid, placed));
                    }
                } else {
                    children.add(child);
                }
            }
        }
        node.add("children", children);
        return node;
    }

    private static boolean isChildOfConverted(String uuid, Map<String, JsonObject> convertedByUuid) {
        for (JsonObject element : convertedByUuid.values()) {
            if (element.has("children") && element.get("children").isJsonArray()) {
                for (JsonElement child : element.getAsJsonArray("children")) {
                    if (child.isJsonPrimitive() && uuid.equals(child.getAsString())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
