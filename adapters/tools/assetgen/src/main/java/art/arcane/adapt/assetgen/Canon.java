package art.arcane.adapt.assetgen;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.DeclarationSet;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.platform.value.Id;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every id the assets must cover: the canonical id files read as source, joined with what the built-in addon declares. */
final class Canon {
    private static final Pattern CLASS = Pattern.compile("\\bclass\\s+(\\w+)");
    private static final Pattern ADAPT_ID = Pattern.compile("Id\\.adapt\\(\"([a-z0-9_./-]+)\"\\)");
    private static final Pattern PARTICLE = Pattern.compile("ParticleSpec\\s+\\w+\\s*=\\s*of\\(\"([a-z0-9_./-]+)\"\\)");
    private static final Pattern VANILLA = Pattern.compile("ParticleSpec\\s+\\w+\\s*=\\s*ParticleSpec\\.of\\(Id\\.minecraft\\(\"([a-z0-9_./-]+)\"\\)\\)");
    private static final String SECTION_TEMPORARY = "// temporary";

    /** A block and whether it has an item form. */
    record Block(Id id, boolean hasItem, boolean faceAttached, boolean collides, int light) {
    }

    final TreeSet<Id> items = new TreeSet<>();
    final TreeMap<Id, Block> blocks = new TreeMap<>();
    final TreeMap<Id, Integer> effects = new TreeMap<>();
    final TreeSet<Id> potions = new TreeSet<>();
    final TreeSet<Id> entityStyles = new TreeSet<>();
    final TreeSet<Id> entityKinds = new TreeSet<>();
    /** Styles of the field kind, each of which needs a look in {@code adapt_fx/fields.json}. */
    final TreeSet<Id> fieldStyles = new TreeSet<>();
    final TreeMap<Id, Id> sounds = new TreeMap<>();
    final TreeMap<Id, ParticleDefinition> declaredParticles = new TreeMap<>();
    final TreeSet<Id> particles = new TreeSet<>();
    final TreeSet<Id> vanillaParticles = new TreeSet<>();
    final TreeMap<Id, CueSource> cues = new TreeMap<>();
    final TreeSet<Id> bindings = new TreeSet<>();
    final TreeSet<Id> bindingCategories = new TreeSet<>();

    static Canon read(Path root) throws IOException {
        Canon canon = new Canon();
        canon.readIds(source(root, "content/src/main/java/art/arcane/adapt/content/declare/AdaptIds.java"));
        Matcher particles = PARTICLE.matcher(source(root, "api/src/main/java/art/arcane/adapt/api/fx/AdaptParticles.java"));
        while (particles.find()) {
            canon.particles.add(Id.adapt(particles.group(1)));
        }
        Matcher vanilla = VANILLA.matcher(source(root, "api/src/main/java/art/arcane/adapt/api/fx/Particles.java"));
        while (vanilla.find()) {
            canon.vanillaParticles.add(Id.minecraft(vanilla.group(1)));
        }
        for (EntityKind kind : EntityKind.values()) {
            canon.entityKinds.add(kind.id());
            canon.entityStyles.add(kind.id());
        }
        canon.fieldStyles.add(EntityKind.FIELD.id());
        DeclarationLog.declare(new BuiltinAddon());
        canon.readDeclarations(DeclarationLog.snapshot());
        return canon;
    }

    private static String source(Path root, String path) throws IOException {
        return Files.readString(root.resolve(path), StandardCharsets.UTF_8);
    }

    private void readIds(String source) {
        String section = "";
        boolean temporary = false;
        for (String line : source.split("\n")) {
            String trimmed = line.trim();
            Matcher type = CLASS.matcher(trimmed);
            if (type.find() && !trimmed.startsWith("*") && !trimmed.startsWith("/")) {
                section = type.group(1);
                temporary = false;
                continue;
            }
            if (trimmed.startsWith("//")) {
                temporary = trimmed.equals(SECTION_TEMPORARY);
                continue;
            }
            Matcher id = ADAPT_ID.matcher(trimmed);
            if (!id.find()) {
                continue;
            }
            Id value = Id.adapt(id.group(1));
            switch (section) {
                case "Items" -> items.add(value);
                case "Blocks" -> blocks.put(value, new Block(value, !temporary, false, true, 0));
                case "Effects" -> effects.put(value, -1);
                case "Potions" -> potions.add(value);
                case "EntityStyles" -> entityStyles.add(value);
                case "Sounds" -> sounds.put(value, null);
                case "Cues" -> cues.putIfAbsent(value, CueSource.renderer());
                default -> {
                }
            }
        }
    }

    private void readDeclarations(DeclarationSet declared) {
        for (CustomItem.Definition<?> item : declared.items().values()) {
            items.add(item.id());
        }
        for (CustomBlock.Definition<?> block : declared.blocks().values()) {
            blocks.put(block.id(), new Block(block.id(), block.hasItem(), block.faceAttached(), block.collides(), block.light()));
        }
        for (CustomEffect.Definition effect : declared.effects().values()) {
            effects.put(effect.id(), effect.color().packed());
        }
        potions.addAll(declared.potions().keySet());
        for (EntityStyle style : declared.entityStyles().values()) {
            entityStyles.add(style.id());
            if (style.kind() == EntityKind.FIELD) {
                fieldStyles.add(style.id());
            }
        }
        for (SoundDefinition sound : declared.sounds().values()) {
            sounds.put(sound.id(), sound.fallback());
        }
        for (ParticleDefinition particle : declared.particles().values()) {
            particles.add(particle.id());
            declaredParticles.put(particle.id(), particle);
        }
        cues.putAll(declared.cues());
        for (Binding binding : declared.bindings().values()) {
            bindings.add(binding.id());
            bindingCategories.add(binding.category());
        }
    }

    /** Ids whose item form needs a model: new items and blocks that keep an item. */
    Map<Id, Boolean> itemForms() {
        TreeMap<Id, Boolean> forms = new TreeMap<>();
        for (Id item : items) {
            forms.put(item, false);
        }
        for (Block block : blocks.values()) {
            if (block.hasItem()) {
                forms.put(block.id(), true);
            }
        }
        return forms;
    }
}
