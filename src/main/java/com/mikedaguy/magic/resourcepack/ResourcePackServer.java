package com.mikedaguy.magic.resourcepack;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Serves a resource pack over a small built-in HTTP server so joining players can be
 * automatically prompted to download it, the same way public servers do - no external
 * file hosting needed. See resource-pack.* in config.yml.
 *
 * The served pack is a merge of every source zip that exists:
 *   - plugins/Magic/resourcepack.zip        (this plugin's own assets, e.g. spell staff models)
 *   - plugins/BetterModel/build.zip         (BetterModel's generated pack - model TEXTURES live
 *                                            here; BetterModel only builds this file, it has no
 *                                            way to deliver it to clients itself, so without this
 *                                            merge its models render textureless)
 *
 * A client can only have one server resource pack applied via setResourcePack, so merging is
 * the only way both sets of assets reach players through a single prompt. On name conflicts
 * (realistically just pack.mcmeta) the later source - BetterModel's - wins, since its
 * pack_format is generated to match the running server version rather than hand-maintained.
 *
 * The merge is refreshed lazily: whenever a player joins, if any source zip changed on disk
 * since the last merge (e.g. after /bm reload), the served bytes and their SHA-1 are rebuilt
 * first, so the client sees a new hash and re-downloads instead of using a stale cache.
 */
public class ResourcePackServer {

    private final JavaPlugin plugin;
    private final String host;
    private final int port;
    private final boolean force;
    private final String promptText;

    private HttpServer server;
    private ExecutorService executor;
    private volatile byte[] packBytes;
    private volatile byte[] sha1Hash;
    // lastModified+length fingerprint of each source zip at the time of the last merge;
    // any difference on the next check triggers a rebuild.
    private String sourcesFingerprint = "";

    public ResourcePackServer(JavaPlugin plugin, String host, int port, boolean force, String promptText) {
        this.plugin = plugin;
        this.host = host;
        this.port = port;
        this.force = force;
        this.promptText = promptText;
    }

    public boolean isAvailable() {
        return packBytes != null;
    }

    public String getDownloadUrl() {
        return "http://" + host + ":" + port + "/resourcepack.zip";
    }

    private File[] sourceZips() {
        File pluginsDir = plugin.getDataFolder().getParentFile();
        return new File[]{
                new File(plugin.getDataFolder(), "resourcepack.zip"),
                new File(pluginsDir, "BetterModel" + File.separator + "build.zip")
        };
    }

    private String fingerprint(File[] sources) {
        StringBuilder sb = new StringBuilder();
        for (File f : sources) {
            sb.append(f.getName()).append(':')
              .append(f.exists() ? f.lastModified() + "/" + f.length() : "absent").append(';');
        }
        return sb.toString();
    }

    /**
     * Rebuilds the served pack from whichever source zips currently exist, if any of them
     * changed since the last build. Returns true if a pack is available afterward.
     */
    private synchronized boolean refreshPack() {
        File[] sources = sourceZips();
        String current = fingerprint(sources);
        if (current.equals(sourcesFingerprint) && packBytes != null) {
            return true;
        }

        // Later sources win on duplicate entry names, so BetterModel's generated pack.mcmeta
        // (correct pack_format for the running server version) beats our hand-written one.
        Map<String, byte[]> entries = new LinkedHashMap<>();
        int found = 0;
        for (File source : sources) {
            if (!source.exists()) continue;
            try (ZipInputStream in = new ZipInputStream(Files.newInputStream(source.toPath()))) {
                ZipEntry entry;
                while ((entry = in.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    entries.put(entry.getName(), readAll(in));
                }
                found++;
            } catch (IOException e) {
                plugin.getLogger().warning("Failed to read resource pack source '" + source + "': " + e.getMessage());
            }
        }

        if (found == 0 || entries.isEmpty()) {
            packBytes = null;
            sha1Hash = null;
            sourcesFingerprint = current;
            return false;
        }

        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (ZipOutputStream out = new ZipOutputStream(buffer)) {
                for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                    out.putNextEntry(new ZipEntry(entry.getKey()));
                    out.write(entry.getValue());
                    out.closeEntry();
                }
            }
            byte[] merged = buffer.toByteArray();
            packBytes = merged;
            sha1Hash = MessageDigest.getInstance("SHA-1").digest(merged);
            sourcesFingerprint = current;
            plugin.getLogger().info("Resource pack rebuilt from " + found + " source zip(s), "
                    + entries.size() + " files, " + (merged.length / 1024) + " KB.");
            return true;
        } catch (IOException | NoSuchAlgorithmException e) {
            plugin.getLogger().warning("Failed to build merged resource pack: " + e.getMessage());
            packBytes = null;
            sha1Hash = null;
            return false;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) {
            out.write(chunk, 0, read);
        }
        return out.toByteArray();
    }

    public void start() {
        if (!refreshPack()) {
            plugin.getLogger().info("resource-pack.enabled is true but no source zips were found "
                    + "(plugins/Magic/resourcepack.zip or plugins/BetterModel/build.zip) - "
                    + "the HTTP server will still start and pick them up when they appear.");
        }

        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/resourcepack.zip", this::handleRequest);
            executor = Executors.newFixedThreadPool(2);
            server.setExecutor(executor);
            server.start();
            plugin.getLogger().info("Serving resource pack at " + getDownloadUrl());
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to start resource pack HTTP server on port " + port + ": " + e.getMessage());
            packBytes = null;
        }
    }

    private void handleRequest(HttpExchange exchange) throws IOException {
        byte[] bytes = packBytes;
        if (bytes == null) {
            exchange.sendResponseHeaders(404, -1);
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "application/zip");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /**
     * Prompts the given player to download the pack, if one is available. Re-checks the
     * source zips first so a /bm reload (or a newly added resourcepack.zip) is picked up
     * by the next join without needing a server restart.
     */
    public void applyTo(Player player) {
        if (!refreshPack()) return;
        Component prompt = promptText != null && !promptText.isEmpty() ? Component.text(promptText) : Component.empty();
        player.setResourcePack(getDownloadUrl(), sha1Hash, prompt, force);
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
