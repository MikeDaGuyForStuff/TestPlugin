# Magic resource pack

Each spell staff item is already tagged with an `item_model` of `magic:<spell_id>`
(see `SpellManager.createItem`), so a model dropped in the right spot here is picked
up automatically - no CustomModelData, no code changes.

Current spell ids: `lightning`, `fireball`, `heal`, `blink`, `shield`.

## Where to export spell staff models from Blockbench

Every spell needs **two** JSON files, not just one - this version does NOT let `item_model`
skip straight to the raw geometry file; it still resolves through the item-definition layer:

- Item definition: `assets/magic/items/<spell_id>.json` - just points at the model:
  ```json
  {"model": {"type": "minecraft:model", "model": "magic:item/<spell_id>"}}
  ```
- Model JSON (the actual Blockbench export): `assets/magic/models/item/<spell_id>.json`
- Texture PNG: `assets/magic/textures/item/<spell_id>.png`, referenced from the model as `magic:item/<spell_id>`

Skipping the item definition file is exactly what caused a solid-looking, correctly-textured,
correctly-namespaced model to still render as the missing-texture checkerboard for a very
long debugging session on `heal` - don't skip it for the other four.

### Blockbench export checklist
1. File → New → **Generic Model** (not Bedrock).
2. Make sure every texture is actually saved to its own PNG (Blockbench can hold a texture
   only embedded in the `.bbmodel` project - check each one's saved state before exporting).
3. File → Export → **Export Java Item Model** (Java, not Bedrock).
4. Fix the exported JSON's `textures` object - Blockbench defaults to unnamespaced paths
   like `block/texture`; change every one to `magic:item/<spell_id>`.
5. Check for any face with `"texture": "#missing"` - that means a UV slot lost its texture
   assignment in Blockbench; reassign it (or fix the JSON by hand) before shipping.
6. Write the small item-definition file above - this step is easy to forget since older
   Minecraft versions and most tutorials don't need it.

## Wizard robes and cloaks (worn appearance)

Robes and cloaks (see `RobeManager`/`CloakManager`) are **not** part of this resource pack at
all anymore - dyed leather armor tagged with a custom equipment model turned out to render as
the missing-texture checkerboard the moment the equipment asset/texture wasn't present (or
the client hadn't finished loading the pack yet), with no reliable vanilla fallback. Instead
they're shown with a **BetterModel** model that replaces the player's appearance outright, the
same mechanism `/wizardform` already used (see `WizardModelManager`) - no vanilla resource
pack involved, no download-timing race.

**BetterModel needs the raw `.bbmodel` Blockbench project file, not any file this
resourcepack folder holds.** `resourcepack/assets/magic/models/item/*.json` and
`resourcepack/assets/magic/textures/item/*` are the *already-exported* vanilla item model/
texture - a different, incompatible format - so they can't be dropped into BetterModel's
models folder directly. Import the actual `.bbmodel` source file instead.

To make a robe or cloak show up:

1. In Blockbench, open (or re-export from) the source `.bbmodel` project for the outfit.
2. Import that `.bbmodel` into BetterModel's own models folder on the server (not this
   resourcepack folder), named exactly `robe_<robe_id>` or `cloak_<cloak_id>`, then have
   BetterModel reload/re-import its models.
3. That's it - `/wizardrobe <id>` / `/wizardcloak <id>` (and rejoin) will pick it up
   automatically once BetterModel has it registered. Until then, the command just tells the
   player the model isn't registered yet.

Current robe ids: `crimson`, `azure`, `verdant`, `obsidian`, `ivory` → BetterModel model names
`robe_crimson`, `robe_azure`, `robe_verdant`, `robe_obsidian`, `robe_ivory`.

Current cloak ids: `cloak1` → BetterModel model name `cloak_cloak1`.

A robe and a cloak can be worn at the same time - they're independent BetterModel slots, so
design cloak models as a layer/overlay on top of a bare body rather than a full outfit.

## Turning this into a usable resource pack

This folder *is* the resource pack source, not the packaged pack itself. To apply it:

1. Zip the **contents** of `resourcepack/` (so `pack.mcmeta` sits at the zip root, not inside a subfolder).
2. Bump `pack_format` in `pack.mcmeta` to match your server's Minecraft version.
3. Either have players apply the zip client-side, or host it and set it as the server's
   enforced resource pack (`resource-pack` / `resource-pack-sha1` in `server.properties`,
   or `Player#setResourcePack` if you want to serve it from the plugin itself later).

The plugin doesn't zip or serve this automatically - it only guarantees the `item_model`
identifiers on spell items line up with whatever pack you build from this folder.
