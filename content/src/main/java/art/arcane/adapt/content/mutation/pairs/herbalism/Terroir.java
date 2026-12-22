package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismEffectMarks;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Discovery, first ability: food picked from a natural plant remembers the biome it grew in, and
 * eating it grants that biome's ward for a few minutes. Wards run per biome, up to a level's limit at once; the same
 * biome's food only refreshes its ward. Bone-mealed, planted and Adapt-grown plants carry no stamp.
 */
public final class Terroir extends PairAbility<Terroir.Config> {
  static final String CUE = "terroir";
  private static final DataKey<String> BIOME = DataKey.adapt("terroir_biome", DataCodecs.STRING);
  private static final Id MUSHROOM_STEW = Id.minecraft("mushroom_stew");
  private static final Set<Id> MUSHROOMS = Set.of(Id.minecraft("red_mushroom"), Id.minecraft("brown_mushroom"));
  private static final Map<Id, Set<Id>> SOURCES = Map.of(
      Id.minecraft("sweet_berries"), Set.of(Id.minecraft("sweet_berry_bush")),
      Id.minecraft("glow_berries"), Set.of(Id.minecraft("cave_vines"), Id.minecraft("cave_vines_plant")),
      Id.minecraft("melon_slice"), Set.of(Id.minecraft("melon")),
      Id.minecraft("chorus_fruit"), Set.of(Id.minecraft("chorus_plant"), Id.minecraft("chorus_flower")),
      Id.minecraft("red_mushroom"), Set.of(Id.minecraft("red_mushroom")),
      Id.minecraft("brown_mushroom"), Set.of(Id.minecraft("brown_mushroom")));
  private static final Id APPLE = Id.minecraft("apple");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id DARKNESS = Id.minecraft("darkness");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Set<String> SNOW_AND_ICE = Set.of("snow", "snow_block", "powder_snow", "ice", "packed_ice",
      "blue_ice", "frosted_ice");
  private static final int VANILLA_FALL_FREE = 3;
  private static final int TICK_MILLIS = 50;
  private static final int SPEED_REFRESH_TICKS = 60;

  private final Map<UUID, Map<Id, Long>> wards = playerState();

  public Terroir(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(DiscoveryFieldNotes.ID);
    setInterval(1000);
  }

  /** What a ward does, in the order biomes are matched against them. */
  enum Ward {
    ALTITUDE(SkillMaterial.KINETICS_AIR),
    FROST(SkillMaterial.SEABORNE_FOAM),
    FIRE(SkillMaterial.NETHER_EMBER),
    MARSH(SkillMaterial.HERBALISM_ROOT),
    TIDE(SkillMaterial.SEABORNE_WATER),
    SHADOW(SkillMaterial.STEALTH_SMOKE),
    VOID(SkillMaterial.RIFT_VOID),
    GROVE(SkillMaterial.HERBALISM_LEAF);

    private final Rgb tint;

    Ward(Rgb tint) {
      this.tint = tint;
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().wardTicksByLevel, level) * (long) TICK_MILLIS, 0), 1);
    statLore(v, byLevel(getConfig().maxWardsByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (player == null || getActiveLevel(player) <= 0 || !natural(block)) {
      return;
    }
    Id source = e.brokenState().type();
    Id biome = block.biome();
    if (ward(biome) == null) {
      return;
    }
    for (ItemEntityRef drop : e.items()) {
      ItemRef stack = drop.item();
      if (forages(stack.type(), source)) {
        ItemRef stamped = stack.copy();
        stamped.data().set(BIOME, biome.toString());
        drop.setItem(stamped);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (e.isCancelled() || result == null || result.isEmpty() || !MUSHROOM_STEW.equals(result.type())
        || getActiveLevel(e.player()) <= 0) {
      return;
    }
    String shared = null;
    for (ItemRef cell : e.matrix()) {
      if (cell == null || cell.isEmpty() || !MUSHROOMS.contains(cell.type())) {
        continue;
      }
      String biome = stamp(cell);
      if (biome == null || (shared != null && !shared.equals(biome))) {
        return;
      }
      shared = biome;
    }
    if (shared != null) {
      ItemRef stamped = result.copy();
      stamped.data().set(BIOME, shared);
      e.setCurrentItem(stamped);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    String biome = stamp(e.item());
    Id id = biome == null ? null : Id.tryParse(biome);
    if (id == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, id);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.isCancelled()) {
      return;
    }
    if (e.cause() == DamageCause.FREEZE && warded(player, Ward.FROST)) {
      e.setCancelled(true);
    } else if (e.cause() == DamageCause.FALL && warded(player, Ward.ALTITUDE)
        && e.damage() <= getConfig().safeFallBlocks - VANILLA_FALL_FREE) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.isCancelled() || e.newEffect() == null
        || e.action() == EntityPotionEffectEvent.Action.REMOVED || e.action() == EntityPotionEffectEvent.Action.CLEARED) {
      return;
    }
    Id type = e.modifiedType();
    if ((POISON.equals(type) && warded(player, Ward.MARSH)) || (DARKNESS.equals(type) && warded(player, Ward.SHADOW))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    wards.remove(e.player().uuid());
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> sustain(player));
      }
    }
  }

  private void sustain(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !player.isOnline()) {
      return;
    }
    if (warded(player, Ward.FROST)) {
      if (player.freezeTicks() > 0) {
        player.setFreezeTicks(0);
      }
      if (onSnowOrIce(player)) {
        player.addEffect(EffectInstance.of(SPEED, SPEED_REFRESH_TICKS, getConfig().frostSpeedAmplifier));
      }
    }
    if (warded(player, Ward.MARSH) && player.hasEffect(POISON)) {
      player.removeEffect(POISON);
    }
    if (warded(player, Ward.SHADOW) && player.hasEffect(DARKNESS)) {
      player.removeEffect(DARKNESS);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Id biome = context(Id.class);
    PlayerRef player = use.player();
    Ward ward = biome == null ? null : ward(biome);
    if (ward == null) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    Map<Id, Long> mine = wards.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    mine.values().removeIf((Long until) -> until <= now);
    int limit = Math.max(1, byLevel(getConfig().maxWardsByLevel, use.level()));
    while (!mine.containsKey(biome) && mine.size() >= limit) {
      Id oldest = mine.entrySet().stream().min(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
      if (oldest == null) {
        break;
      }
      mine.remove(oldest);
    }
    int ticks = wardTicks(player, use.level());
    mine.put(biome, now + ticks);
    grant(player, ward, ticks);
    HerbalismFidelity.cue(this, player.location().add(0D, 1D, 0D), CUE,
        FxArgs.builder().id("biome", biome).color("tint", ward.tint).text("ward", ward.name()).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .dustBurst(ward.tint, 14, 0.5D, 1.0F)
            .sound(Sounds.ENTITY_PLAYER_BURP, 0.3F, 1.1F)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.25F, 1.5F));
    addStat(player, "herbalism.terroir.wards", 1);
    return Outcome.QUIET;
  }

  private int wardTicks(PlayerRef player, int level) {
    PlayerProfile data = AdaptApi.players().find(player).orElse(null);
    int biomes = data == null ? 0 : FirstVisits.biomeCount(data);
    long bonus = Math.min(getConfig().bonusCapTicks, (long) biomes * getConfig().perBiomeBonusTicks);
    return (int) Math.min(Integer.MAX_VALUE, byLevel(getConfig().wardTicksByLevel, level) + bonus);
  }

  private void grant(PlayerRef player, Ward ward, int ticks) {
    switch (ward) {
      case FIRE -> effect(player, "fire_resistance", ticks);
      case TIDE -> {
        effect(player, "water_breathing", ticks);
        effect(player, "dolphins_grace", ticks);
      }
      case SHADOW -> effect(player, "night_vision", ticks);
      case VOID -> effect(player, "slow_falling", ticks);
      case GROVE -> effect(player, "regeneration", Math.min(ticks, getConfig().regenTicks));
      default -> {
      }
    }
  }

  private void effect(PlayerRef player, String path, int ticks) {
    Id type = Id.minecraft(path);
    HerbalismEffectMarks.mark(player, type, System.currentTimeMillis() + (long) ticks * TICK_MILLIS);
    player.addEffect(EffectInstance.of(type, ticks, 0));
  }

  /** Whether a live ward of this kind is held; false once the ability is lost. */
  boolean warded(PlayerRef player, Ward kind) {
    Map<Id, Long> mine = wards.get(player.uuid());
    if (mine == null || mine.isEmpty() || getActiveLevel(player) <= 0) {
      return false;
    }
    long now = AdaptApi.clock().tick();
    for (Map.Entry<Id, Long> held : mine.entrySet()) {
      if (held.getValue() > now && ward(held.getKey()) == kind) {
        return true;
      }
    }
    return false;
  }

  /** How many biome wards the player holds right now. */
  int held(PlayerRef player) {
    Map<Id, Long> mine = wards.get(player.uuid());
    long now = AdaptApi.clock().tick();
    return mine == null ? 0 : (int) mine.values().stream().filter((Long until) -> until > now).count();
  }

  @Nullable Ward ward(Id biome) {
    String path = biome.path();
    for (Ward ward : Ward.values()) {
      for (String token : tokens(ward)) {
        if (path.contains(token)) {
          return ward;
        }
      }
    }
    return null;
  }

  private List<String> tokens(Ward ward) {
    Config config = getConfig();
    return switch (ward) {
      case ALTITUDE -> config.altitudeBiomes;
      case FROST -> config.frostBiomes;
      case FIRE -> config.fireBiomes;
      case MARSH -> config.marshBiomes;
      case TIDE -> config.tideBiomes;
      case SHADOW -> config.shadowBiomes;
      case VOID -> config.voidBiomes;
      case GROVE -> config.groveBiomes;
    };
  }

  private static boolean forages(Id food, Id source) {
    if (APPLE.equals(food)) {
      return source.isMinecraft() && source.path().endsWith("_leaves");
    }
    Set<Id> sources = SOURCES.get(food);
    return sources != null && sources.contains(source);
  }

  private static boolean natural(BlockRef block) {
    return !Mutations.farmed(block) && !XpProvenance.wasPlaced(block) && !XpProvenance.isBonemealed(block);
  }

  private static @Nullable String stamp(@Nullable ItemRef item) {
    return item == null || item.isEmpty() ? null : item.data().get(BIOME);
  }

  private static boolean onSnowOrIce(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    return SNOW_AND_ICE.contains(feet.type().path()) || SNOW_AND_ICE.contains(feet.relative(0, -1, 0).type().path());
  }

  @ConfigDescription("Food foraged from natural plants remembers its biome; eating it grants that biome's ward for a few minutes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a ward lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep wards up longer after a meal.")
    int[] wardTicksByLevel = {3600, 6000, 9600};
    @ConfigDoc(value = "Wards from different biomes held at once at levels 1, 2 and 3.", impact = "Higher values let you stack protection from more places.")
    int[] maxWardsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks every biome you have visited adds to each ward.", impact = "Higher values reward travel more.")
    int perBiomeBonusTicks = 200;
    @ConfigDoc(value = "Most ticks visited biomes can add to a ward.", impact = "Higher values let a well-travelled explorer ward for longer.")
    int bonusCapTicks = 2400;
    @ConfigDoc(value = "Ticks of Regeneration I a plains, forest or meadow meal gives.", impact = "Higher values heal longer after a meal.")
    int regenTicks = 400;
    @ConfigDoc(value = "Fall height in blocks the mountain ward takes no damage below.", impact = "Higher values forgive longer falls.")
    int safeFallBlocks = 8;
    @ConfigDoc(value = "Speed amplifier the frost ward gives on snow and ice, 0 for Speed I.", impact = "Higher values run faster across snow.")
    int frostSpeedAmplifier = 0;
    @ConfigDoc(value = "Biome name parts that give the mountain ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> altitudeBiomes = new ArrayList<>(List.of("windswept", "peaks", "mountain"));
    @ConfigDoc(value = "Biome name parts that give the frost ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> frostBiomes = new ArrayList<>(List.of("snowy", "frozen", "ice_spikes"));
    @ConfigDoc(value = "Biome name parts that give the fire ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> fireBiomes = new ArrayList<>(List.of("desert", "badlands", "savanna", "nether_wastes",
        "soul_sand_valley", "crimson_forest", "warped_forest", "basalt_deltas"));
    @ConfigDoc(value = "Biome name parts that give the poison ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> marshBiomes = new ArrayList<>(List.of("swamp", "mangrove", "jungle"));
    @ConfigDoc(value = "Biome name parts that give the water ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> tideBiomes = new ArrayList<>(List.of("ocean", "beach", "river"));
    @ConfigDoc(value = "Biome name parts that give the dark ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> shadowBiomes = new ArrayList<>(List.of("dark_forest", "lush_caves", "deep_dark"));
    @ConfigDoc(value = "Biome name parts that give the end ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> voidBiomes = new ArrayList<>(List.of("the_end", "end_highlands", "end_midlands", "end_barrens", "small_end_islands"));
    @ConfigDoc(value = "Biome name parts that give the meadow ward.", impact = "A biome whose name holds any of these gives that ward.")
    List<String> groveBiomes = new ArrayList<>(List.of("plains", "forest", "meadow", "cherry"));
  }
}
