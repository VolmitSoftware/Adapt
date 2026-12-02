package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.CustomMenu;
import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.api.declare.DeclarationSet;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every declaration made so far. It needs no running core: a mod platform fills it at mod construction, before
 * registries freeze, and a platform without registries fills it the first time something asks. Nothing on a server's
 * startup path touches this class.
 */
@ApiStatus.Internal
public final class DeclarationLog {
  private static final Set<String> DECLARED = new HashSet<>();
  private static final Map<Id, CustomItem.Definition<?>> ITEMS = new LinkedHashMap<>();
  private static final Map<Id, CustomBlock.Definition<?>> BLOCKS = new LinkedHashMap<>();
  private static final Map<Id, EntityStyle> ENTITY_STYLES = new LinkedHashMap<>();
  private static final Map<Id, CustomEffect.Definition> EFFECTS = new LinkedHashMap<>();
  private static final Map<Id, CustomPotion.Definition> POTIONS = new LinkedHashMap<>();
  private static final Map<Id, ItemComponent.Definition<?>> COMPONENTS = new LinkedHashMap<>();
  private static final Map<Id, ParticleDefinition> PARTICLES = new LinkedHashMap<>();
  private static final Map<Id, SkillPalette> PALETTES = new LinkedHashMap<>();
  private static final Map<Id, SoundDefinition> SOUNDS = new LinkedHashMap<>();
  private static final Map<Id, CueSource> CUES = new LinkedHashMap<>();
  private static final Map<Id, Binding> BINDINGS = new LinkedHashMap<>();
  private static final Map<Id, MotionAbility> MOTIONS = new LinkedHashMap<>();
  private static final Map<Id, CustomMenu> MENUS = new LinkedHashMap<>();

  private DeclarationLog() {
  }

  /** Runs the addon's {@code declare} once per namespace; later calls for that namespace do nothing. */
  public static synchronized void declare(AdaptAddon addon) {
    String namespace = Objects.requireNonNull(addon, "addon").namespace();
    if (DECLARED.add(namespace)) {
      addon.declare(new Collector(namespace));
    }
  }

  /** What is declared now, after declaring every installed addon that has not declared yet. */
  public static synchronized DeclarationSet snapshot() {
    HostKey key = Engine.key();
    if (key != null) {
      for (InstalledAddon installed : Engine.addons().snapshot(key)) {
        declare(installed.addon());
      }
    }
    return new Snapshot();
  }

  /** The fallback of a declared particle, or null for an id nothing declared. */
  public static synchronized ParticleDefinition particle(Id id) {
    return PARTICLES.get(id);
  }

  /** The declared effect under this id, or null. */
  public static synchronized CustomEffect.Definition effect(Id id) {
    return EFFECTS.get(id);
  }

  /** The declared cue under this id, or null. */
  public static synchronized CueSource cue(Id id) {
    return CUES.get(id);
  }

  /** Whether a declared binding activates the adaptation, mutated adaptation or signature {@code owner}. */
  public static synchronized boolean bound(Id owner) {
    for (Binding binding : BINDINGS.values()) {
      if (binding.ownedBy(owner)) {
        return true;
      }
    }
    return false;
  }

  /** The declared sound under this id, or null. */
  public static synchronized SoundDefinition sound(Id id) {
    return SOUNDS.get(id);
  }

  private static synchronized <V> void put(Map<Id, V> map, String kind, String namespace, Id id, V value) {
    if (!Objects.requireNonNull(id, "id").namespace().equals(namespace)) {
      throw new IllegalArgumentException("The " + kind + " " + id + " is outside the namespace " + namespace);
    }
    V previous = map.putIfAbsent(id, Objects.requireNonNull(value, kind));
    if (previous != null && !previous.equals(value)) {
      throw new IllegalStateException("The " + kind + " " + id + " is already declared differently");
    }
  }

  private static synchronized String digest() {
    Set<String> lines = new TreeSet<>();
    collect(lines, "item", ITEMS);
    collect(lines, "block", BLOCKS);
    collect(lines, "entity_style", ENTITY_STYLES);
    collect(lines, "effect", EFFECTS);
    collect(lines, "potion", POTIONS);
    collect(lines, "component", COMPONENTS);
    collect(lines, "particle", PARTICLES);
    collect(lines, "sound", SOUNDS);
    collect(lines, "cue", CUES);
    collect(lines, "binding", BINDINGS);
    collect(lines, "motion", MOTIONS);
    collect(lines, "menu", MENUS);
    MessageDigest sha;
    try {
      sha = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    for (String line : lines) {
      sha.update(line.getBytes(StandardCharsets.UTF_8));
      sha.update((byte) '\n');
    }
    byte[] hash = sha.digest();
    StringBuilder hex = new StringBuilder(16);
    for (int index = 0; index < 8; index++) {
      hex.append(Character.forDigit((hash[index] >> 4) & 0xF, 16)).append(Character.forDigit(hash[index] & 0xF, 16));
    }
    return hex.toString();
  }

  private static void collect(Set<String> lines, String kind, Map<Id, ?> map) {
    for (Id id : map.keySet()) {
      lines.add(kind + ' ' + id);
    }
  }

  private static <V> Map<Id, V> copy(Map<Id, V> map) {
    return Collections.unmodifiableMap(new LinkedHashMap<>(map));
  }

  private static final class Collector implements Declarations {
    private final String namespace;

    private Collector(String namespace) {
      this.namespace = namespace;
    }

    @Override
    public String namespace() {
      return namespace;
    }

    @Override
    public void item(CustomItem.Definition<?> item) {
      put(ITEMS, "item", namespace, item.id(), item);
    }

    @Override
    public void block(CustomBlock.Definition<?> block) {
      put(BLOCKS, "block", namespace, block.id(), block);
    }

    @Override
    public void entityStyle(EntityStyle style) {
      put(ENTITY_STYLES, "entity style", namespace, style.id(), style);
    }

    @Override
    public void effect(CustomEffect.Definition effect) {
      put(EFFECTS, "effect", namespace, effect.id(), effect);
    }

    @Override
    public void potion(CustomPotion.Definition potion) {
      put(POTIONS, "potion", namespace, potion.id(), potion);
    }

    @Override
    public void component(ItemComponent.Definition<?> component) {
      put(COMPONENTS, "component", namespace, component.id(), component);
    }

    @Override
    public void particle(ParticleDefinition particle) {
      put(PARTICLES, "particle", namespace, particle.id(), particle);
    }

    @Override
    public void palette(SkillPalette palette) {
      put(PALETTES, "palette", namespace, palette.skill(), palette);
    }

    @Override
    public void sound(SoundDefinition sound) {
      put(SOUNDS, "sound", namespace, sound.id(), sound);
    }

    @Override
    public void cue(Id id, CueSource source) {
      put(CUES, "cue", namespace, id, source);
    }

    @Override
    public void binding(Binding binding) {
      put(BINDINGS, "binding", namespace, binding.id(), binding);
    }

    @Override
    public void motion(Id id, MotionAbility kernel) {
      put(MOTIONS, "motion", namespace, id, kernel);
    }

    @Override
    public void menu(CustomMenu menu) {
      put(MENUS, "menu", namespace, menu.id(), menu);
    }
  }

  private static final class Snapshot implements DeclarationSet {
    private final Map<Id, CustomItem.Definition<?>> items = copy(ITEMS);
    private final Map<Id, CustomBlock.Definition<?>> blocks = copy(BLOCKS);
    private final Map<Id, EntityStyle> entityStyles = copy(ENTITY_STYLES);
    private final Map<Id, CustomEffect.Definition> effects = copy(EFFECTS);
    private final Map<Id, CustomPotion.Definition> potions = copy(POTIONS);
    private final Map<Id, ItemComponent.Definition<?>> components = copy(COMPONENTS);
    private final Map<Id, ParticleDefinition> particles = copy(PARTICLES);
    private final Map<Id, SkillPalette> palettes = copy(PALETTES);
    private final Map<Id, SoundDefinition> sounds = copy(SOUNDS);
    private final Map<Id, CueSource> cues = copy(CUES);
    private final Map<Id, Binding> bindings = copy(BINDINGS);
    private final Map<Id, MotionAbility> motions = copy(MOTIONS);
    private final Map<Id, CustomMenu> menus = copy(MENUS);
    private final String fingerprint = digest();

    @Override
    public Map<Id, CustomItem.Definition<?>> items() {
      return items;
    }

    @Override
    public Map<Id, CustomBlock.Definition<?>> blocks() {
      return blocks;
    }

    @Override
    public Map<Id, EntityStyle> entityStyles() {
      return entityStyles;
    }

    @Override
    public Map<Id, CustomEffect.Definition> effects() {
      return effects;
    }

    @Override
    public Map<Id, CustomPotion.Definition> potions() {
      return potions;
    }

    @Override
    public Map<Id, ItemComponent.Definition<?>> components() {
      return components;
    }

    @Override
    public Map<Id, ParticleDefinition> particles() {
      return particles;
    }

    @Override
    public Map<Id, SkillPalette> palettes() {
      return palettes;
    }

    @Override
    public Map<Id, SoundDefinition> sounds() {
      return sounds;
    }

    @Override
    public Map<Id, CueSource> cues() {
      return cues;
    }

    @Override
    public Map<Id, Binding> bindings() {
      return bindings;
    }

    @Override
    public Map<Id, MotionAbility> motions() {
      return motions;
    }

    @Override
    public Map<Id, CustomMenu> menus() {
      return menus;
    }

    @Override
    public String fingerprint() {
      return fingerprint;
    }
  }
}
