package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EndermanAttackPlayerEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Discovery leading Crafting, third ability: each worn armor trim cuts the damage the creatures of its template's home
 * structure deal, and at level 3 four pieces of one home add that home's set perk.
 */
public final class TrimLore extends PairAbility<TrimLore.Config> {
  static final Id CUE = Id.adapt("discovery/trim_lore");
  /** The trim pattern a smithing table put on the piece, written as the trim is applied. */
  static final DataKey<String> TRIM = DataKey.adapt("trim_pattern", DataCodecs.STRING);
  private static final String TEMPLATE_SUFFIX = "_armor_trim_smithing_template";
  private static final String BIOME = "biome:";
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private static final double[] PIECE_HEIGHT = {1.75D, 1.3D, 0.85D, 0.2D};
  private static final Set<EntityPotionEffectEvent.Cause> HOSTILE = EnumSet.of(EntityPotionEffectEvent.Cause.ATTACK,
      EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, EntityPotionEffectEvent.Cause.WITHER_ROSE,
      EntityPotionEffectEvent.Cause.UNKNOWN);
  private static final Map<String, Id> WARDED = Map.of("fortress", Id.minecraft("wither"), "deep_dark",
      Id.minecraft("darkness"), "ocean", Id.minecraft("mining_fatigue"), "desert", Id.minecraft("hunger"), "jungle",
      Id.minecraft("poison"));
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id PIGLIN = Id.minecraft("piglin");
  private static final Id FANGS = Id.minecraft("evoker_fangs");
  private static final Set<Id> WIND = Set.of(Id.minecraft("wind_charge"), Id.minecraft("breeze_wind_charge"));
  private static final ParticleSpec SPARK = ParticleSpec.of(Id.minecraft("enchanted_hit"));
  private static final Id EQUIP = Id.minecraft("item.armor.equip_netherite");

  public TrimLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coast_armor_trim_smithing_template"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(perPiece(level), 0), 1);
    statLore(v, onOff(level >= getConfig().perkLevel), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Records the trim a smithing table applies, for any player, so the piece counts once its wearer learns this. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareResultEvent e) {
    ItemRef result = e.result();
    if (e.kind() != InventoryKind.SMITHING || result == null || result.isEmpty() || e.inputs().isEmpty()) {
      return;
    }
    String pattern = pattern(e.inputs().getFirst());
    if (pattern != null) {
      ItemRef trimmed = result.copy();
      trimmed.data().set(TRIM, pattern);
      e.setResult(trimmed);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef source = e.causingEntity() != null ? e.causingEntity() : e.damager();
    if (source instanceof PlayerRef || !(source instanceof MobRef || e.damager().type().equals(FANGS))) {
      return;
    }
    fire(player, source, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    EntityRef source = e.causingEntity() != null ? e.causingEntity() : e.damager();
    double cut = reduction(player, source, use.level());
    boolean fangs = e.damager().type().equals(FANGS) && perk(player, "raid", use.level());
    if (cut <= 0D && !fangs) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - cut) * (fangs ? getConfig().fangShare : 1D));
    int slot = turningPiece(player, source);
    Vec3 away = source.location().position().subtract(player.location().position()).withY(0D);
    FxArgs args = FxArgs.builder().number("height", PIECE_HEIGHT[slot])
        .vector("from", away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : away.normalize()).build();
    cue(player.location(), new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(SPARK, 4, 0D, PIECE_HEIGHT[slot], 0D, 0.2D, 0.05D)
        .sound(EQUIP, 0.4F, 1.1F));
    return Outcome.QUIET;
  }

  /** The share of a hit from {@code source} the worn trims take off, capped, halved for bosses. */
  double reduction(PlayerRef player, EntityRef source, int level) {
    String home = home(source);
    if (home == null) {
      return 0D;
    }
    Worn worn = worn(player);
    double pieces = worn.count(home) + worn.trail() * getConfig().trailRuinShare;
    double cut = perPiece(level) * pieces;
    if (getConfig().bosses.contains(source.type().toString())) {
      cut *= getConfig().bossShare;
    }
    return Math.max(0D, Math.min(getConfig().cap, cut));
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.newEffect() == null || !HOSTILE.contains(e.cause())
        || (e.action() != EntityPotionEffectEvent.Action.ADDED && e.action() != EntityPotionEffectEvent.Action.CHANGED)) {
      return;
    }
    int level = getActiveLevel(player);
    for (Map.Entry<String, Id> warded : WARDED.entrySet()) {
      if (warded.getValue().equals(e.modifiedType()) && perk(player, warded.getKey(), level)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityTargetEvent e) {
    if (e.reason() == EntityTargetEvent.Reason.CLOSEST_PLAYER && PIGLIN.equals(e.entity().type())
        && e.target() instanceof PlayerRef player && perk(player, "bastion", getActiveLevel(player))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EndermanAttackPlayerEvent e) {
    if (!e.isCancelled() && perk(e.player(), "end", getActiveLevel(e.player()))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && player.hasEffect(LEVITATION) && perk(player, "end_city", getActiveLevel(player))) {
      player.removeEffect(LEVITATION);
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityKnockbackEvent e) {
    EntityRef by = e.source();
    if (e.entity() instanceof PlayerRef player && by != null && WIND.contains(by.type())
        && perk(player, "trial", getActiveLevel(player))) {
      e.setCancelled(true);
    }
  }

  /** Whether four worn pieces share {@code home} at a level that has set perks. */
  boolean perk(PlayerRef player, String home, int level) {
    return level >= getConfig().perkLevel && worn(player).count(home) >= getConfig().setPieces;
  }

  /** The worn pieces' homes, read on every check so a swapped piece counts at once. */
  Worn worn(PlayerRef player) {
    Map<String, Integer> homes = new HashMap<>();
    int trail = 0;
    for (EquipmentSlot slot : ARMOR) {
      String pattern = player.equipment(slot).data().get(TRIM);
      if (pattern == null) {
        continue;
      }
      if (getConfig().trailRuinPatterns.contains(pattern)) {
        trail++;
      }
      String home = patternHome(pattern);
      if (home != null) {
        homes.merge(home, 1, Integer::sum);
      }
    }
    return new Worn(homes, trail);
  }

  /** The armor slot index whose trim matches the attacker's home, for the cue; the chest when none does. */
  private int turningPiece(PlayerRef player, EntityRef source) {
    String home = home(source);
    for (int index = 0; index < ARMOR.length; index++) {
      String pattern = player.equipment(ARMOR[index]).data().get(TRIM);
      if (pattern != null && (home != null && home.equals(patternHome(pattern))
          || getConfig().trailRuinPatterns.contains(pattern))) {
        return index;
      }
    }
    return 1;
  }

  /** The home whose creatures include {@code source}: by type, or by the biome it stands in. */
  @Nullable String home(EntityRef source) {
    String type = source.type().toString();
    String biome = BIOME + source.location().world().blockAt(source.location()).biome();
    for (String line : getConfig().homes) {
      Home home = Home.parse(line);
      if (home != null && (home.creatures().contains(type) || home.creatures().contains(biome))) {
        return home.name();
      }
    }
    return null;
  }

  private @Nullable String patternHome(String pattern) {
    for (String line : getConfig().homes) {
      Home home = Home.parse(line);
      if (home != null && home.patterns().contains(pattern)) {
        return home.name();
      }
    }
    return null;
  }

  /** The trim pattern of a smithing template, such as {@code rib}; null for anything else. */
  static @Nullable String pattern(@Nullable ItemRef template) {
    if (template == null || template.isEmpty() || !template.type().path().endsWith(TEMPLATE_SUFFIX)) {
      return null;
    }
    String path = template.type().path();
    return path.substring(0, path.length() - TEMPLATE_SUFFIX.length());
  }

  double perPiece(int level) {
    return Math.max(0D, byLevel(getConfig().perPieceByLevel, level));
  }

  record Worn(Map<String, Integer> homes, int trail) {
    int count(String home) {
      return homes.getOrDefault(home, 0);
    }
  }

  /** One config line {@code name;pattern,pattern;creature,creature}. */
  private record Home(String name, List<String> patterns, List<String> creatures) {
    static @Nullable Home parse(String line) {
      String[] parts = line.split(";", -1);
      if (parts.length != 3) {
        return null;
      }
      return new Home(parts[0].trim(), split(parts[1]), split(parts[2]));
    }

    private static List<String> split(String list) {
      List<String> out = new ArrayList<>();
      for (String entry : list.split(",")) {
        if (!entry.isBlank()) {
          out.add(entry.trim());
        }
      }
      return out;
    }
  }

  @ConfigDescription("Each worn armor trim cuts damage from the creatures of its template's home structure, with a set perk for four of one home.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage taken off per trimmed piece of the attacker's home at levels 1, 2 and 3.", impact = "Higher values make each trim guard more.")
    double[] perPieceByLevel = {0.06D, 0.09D, 0.12D};
    @ConfigDoc(value = "Share of a piece a trail ruin trim counts toward every home.", impact = "Higher values make trail ruin trims guard more.")
    double trailRuinShare = 0.25D;
    @ConfigDoc(value = "Trail ruin trim patterns, which count toward every home.", impact = "Adding one makes it count everywhere.")
    List<String> trailRuinPatterns = new ArrayList<>(List.of("wayfinder", "raiser", "shaper", "host"));
    @ConfigDoc(value = "Share of the cut that applies to bosses.", impact = "Higher values guard more against bosses.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "Bosses, which take only the boss share of the cut.", impact = "Adding one halves the cut against it.")
    List<String> bosses = new ArrayList<>(List.of("minecraft:wither", "minecraft:ender_dragon", "minecraft:warden"));
    @ConfigDoc(value = "Largest share of a hit this ability takes off.", impact = "Higher values let full sets guard more.")
    double cap = 0.48D;
    @ConfigDoc(value = "Level from which four pieces of one home add its set perk.", impact = "Lower values give set perks sooner.")
    int perkLevel = 3;
    @ConfigDoc(value = "Pieces of one home a set perk needs.", impact = "Lower values make set perks easier to reach.")
    int setPieces = 4;
    @ConfigDoc(value = "Share of evoker fang damage left with a full raid set.", impact = "Lower values make fangs weaker.")
    double fangShare = 0.5D;
    @ConfigDoc(value = "Homes as name;trim patterns;creatures, where a creature may be biome:<id> for everything in that biome.", impact = "Editing a line changes which trims guard against which creatures.")
    List<String> homes = new ArrayList<>(List.of(
        "raid;sentry,vex;minecraft:pillager,minecraft:vindicator,minecraft:evoker,minecraft:illusioner,minecraft:vex,minecraft:ravager,minecraft:evoker_fangs",
        "fortress;rib;minecraft:wither_skeleton,minecraft:blaze,minecraft:wither",
        "bastion;snout;minecraft:piglin,minecraft:piglin_brute,minecraft:hoglin,minecraft:zoglin",
        "deep_dark;ward,silence;minecraft:warden,biome:minecraft:deep_dark",
        "ocean;tide,coast;minecraft:guardian,minecraft:elder_guardian,minecraft:drowned",
        "desert;dune;minecraft:husk",
        "jungle;wild;minecraft:spider,minecraft:cave_spider",
        "end;eye;minecraft:enderman,minecraft:endermite,minecraft:ender_dragon",
        "end_city;spire;minecraft:shulker",
        "trial;flow,bolt;minecraft:breeze,minecraft:bogged"));
  }
}
