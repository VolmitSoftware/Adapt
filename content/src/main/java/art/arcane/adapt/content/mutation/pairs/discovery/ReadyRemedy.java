package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Brewing, first ability: Discovery reads the hazard ahead, lava or fire in your path or under your
 * landing, a long fall, drowning water, a poisoner you have read closing in, and the matching potion you carry is
 * already in you when it lands, lasting longer than you brewed it.
 */
public final class ReadyRemedy extends PairAbility<ReadyRemedy.Config> {
  private static final Set<Id> BURNING = Set.of(Id.minecraft("lava"), Id.minecraft("fire"), Id.minecraft("soul_fire"),
      Id.minecraft("magma_block"));
  private static final Id WATER = Id.minecraft("water");
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;
  private static final int LANDING_STEPS = 120;
  private static final int SAFE_FALL = 3;
  private static final double EPF_PER_LEVEL = 3D;
  private static final double EPF_CAP = 20D;
  private static final double EPF_SHARE = 0.04D;
  private static final Id FEATHER_FALLING = Id.minecraft("feather_falling");
  private static final Set<Id> POISONERS = Set.of(Id.minecraft("cave_spider"), Id.minecraft("bee"),
      Id.minecraft("witch"), Id.minecraft("bogged"), Id.minecraft("wither_skeleton"));
  private static final Id DRINK = Id.minecraft("entity.witch.drink");

  private final Map<UUID, long[]> lastDrunk = playerState();

  /** The four hazards, each with the effect that answers it and the tint its swirl takes. */
  public enum Hazard {
    LAVA(Id.minecraft("fire_resistance"), new Rgb(0xE4, 0x9A, 0x3A)),
    FALL(Id.minecraft("slow_falling"), new Rgb(0xF3, 0xCF, 0xB9)),
    DROWNING(Id.minecraft("water_breathing"), new Rgb(0x2E, 0x52, 0x99)),
    THREAT(Id.minecraft("regeneration"), new Rgb(0xCD, 0x5C, 0xAB));

    private final Id answer;
    private final Rgb tint;

    Hazard(Id answer, Rgb tint) {
      this.answer = answer;
      this.tint = tint;
    }

    public Id answer() {
      return answer;
    }
  }

  /** What one drink answers. */
  private record Drink(Hazard hazard) {
  }

  public ReadyRemedy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    setInterval(200);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(durationBonus(level), 0), 1);
    statLore(v, Format.duration((double) getConfig().pvpGateMillis, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> check(player));
      }
    }
  }

  /** One look ahead: every hazard that is coming and not on its cooldown draws its potion. */
  void check(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !player.isOnline() || player.isDead()
        || CombatTag.inPvp(player, getConfig().pvpGateMillis)) {
      return;
    }
    for (Hazard hazard : Hazard.values()) {
      if (!player.hasEffect(hazard.answer) && ready(player, hazard) && coming(player, hazard)) {
        fire(player, null, player.location(), false, new Drink(hazard));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Drink drink = context(Drink.class);
    PlayerRef player = use.player();
    if (drink == null) {
      return Outcome.MISSED;
    }
    Hazard hazard = drink.hazard();
    CarriedPotions.Pick pick = CarriedPotions.best(player, (List<EffectInstance> effects) -> answers(effects, hazard),
        (List<EffectInstance> effects) -> CarriedPotions.amplifier(effects, Set.of(hazard.answer)) * 1_000_000D
            + CarriedPotions.duration(effects, Set.of(hazard.answer)));
    if (pick == null) {
      return Outcome.MISSED;
    }
    CarriedPotions.drink(player, pick, CarriedPotions.stretched(pick.effects(), 1D + durationBonus(use.level())));
    lastDrunk.computeIfAbsent(player.uuid(), (UUID id) -> new long[Hazard.values().length])[hazard.ordinal()]
        = AdaptApi.clock().millis();
    HudStatus.cooldown(player, this, getConfig().hazardCooldownMillis);
    Rgb tint = hazard.tint;
    cue(player, new FxCue(DiscoveryDeclarations.CUE_READY_REMEDY, FxArgs.builder().color("tint", tint)
        .integer("hazard", hazard.ordinal()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
          Vec3 mouth = new Vec3(0D, 1.55D, 0D);
          fx.particle(Particles.dust(tint, 1.0F), 4, hand.x(), hand.y(), hand.z(), 0.06D, 0D);
          fx.particle(Particles.dust(tint, 1.0F), 4, mouth.x(), mouth.y(), mouth.z(), 0.12D, 0D);
          fx.sound(DRINK, 0.7F, 1.6F);
        });
    return Outcome.QUIET;
  }

  private boolean ready(PlayerRef player, Hazard hazard) {
    long[] drunk = lastDrunk.get(player.uuid());
    return drunk == null || AdaptApi.clock().millis() - drunk[hazard.ordinal()] >= getConfig().hazardCooldownMillis;
  }

  /** Whether a potion with these effects answers {@code hazard} and nothing it would hurt or heal outright. */
  static boolean answers(List<EffectInstance> effects, Hazard hazard) {
    return Brews.carries(effects, Set.of(hazard.answer)) && !Brews.anyHarmful(effects)
        && !Brews.carries(effects, Set.of(Brews.INSTANT_HEALTH));
  }

  boolean coming(PlayerRef player, Hazard hazard) {
    return switch (hazard) {
      case LAVA -> lavaAhead(player);
      case FALL -> longFall(player);
      case DROWNING -> drowning(player);
      case THREAT -> threat(player);
    };
  }

  private boolean lavaAhead(PlayerRef player) {
    Vec3 at = player.location().position();
    Vec3 motion = player.velocity();
    double flat = Math.sqrt(motion.x() * motion.x() + motion.z() * motion.z());
    WorldRef world = player.world();
    if (flat > getConfig().minWalkSpeed) {
      for (int step = 1; step <= getConfig().lookAheadBlocks; step++) {
        double x = at.x() + motion.x() / flat * step;
        double z = at.z() + motion.z() / flat * step;
        for (int dy = -1; dy <= 1; dy++) {
          if (BURNING.contains(world.blockAt((int) Math.floor(x), (int) Math.floor(at.y()) + dy, (int) Math.floor(z)).type())) {
            return true;
          }
        }
      }
    }
    Landing landing = player.isOnGround() ? null : landing(player);
    return landing != null && BURNING.contains(landing.block());
  }

  private boolean longFall(PlayerRef player) {
    if (player.isOnGround() || player.isInWater() || player.velocity().y() > 0D) {
      return false;
    }
    Landing landing = landing(player);
    if (landing == null || WATER.equals(landing.block()) || BURNING.contains(landing.block())) {
      return false;
    }
    double fall = player.fallDistance() + Math.max(0D, player.location().position().y() - landing.y());
    return damage(player, fall) >= getConfig().fallDamageTrigger;
  }

  /** Fall damage of a fall of {@code distance} blocks after Feather Falling on the armor the player wears. */
  double damage(PlayerRef player, double distance) {
    double protection = 0D;
    for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      ItemRef piece = player.equipment(slot);
      if (piece != null && !piece.isEmpty()) {
        protection += piece.enchantmentLevel(FEATHER_FALLING) * EPF_PER_LEVEL;
      }
    }
    return Math.max(0D, distance - SAFE_FALL) * (1D - Math.min(EPF_CAP, protection) * EPF_SHARE);
  }

  /** The block the player would land in and the height of its top, or null when no floor is in reach. */
  private @Nullable Landing landing(PlayerRef player) {
    Vec3 at = player.location().position();
    Vec3 motion = player.velocity();
    double x = at.x();
    double y = at.y();
    double z = at.z();
    double vy = motion.y();
    WorldRef world = player.world();
    for (int tick = 0; tick < LANDING_STEPS; tick++) {
      x += motion.x();
      z += motion.z();
      y += vy;
      vy = (vy - GRAVITY) * DRAG;
      BlockRef block = world.blockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
      if (BURNING.contains(block.type()) || WATER.equals(block.type())) {
        return new Landing(block.type(), y);
      }
      if (block.isSolid()) {
        return new Landing(block.type(), Math.floor(y) + 1D);
      }
    }
    return null;
  }

  private record Landing(Id block, double y) {
  }

  private boolean drowning(PlayerRef player) {
    Loc eye = player.eyeLocation();
    WorldRef world = player.world();
    if (!WATER.equals(world.blockAt(eye.blockX(), eye.blockY(), eye.blockZ()).type())
        || player.remainingAir() >= player.maximumAir() * getConfig().airFraction) {
      return false;
    }
    for (int above = 1; above <= getConfig().airPocketReach; above++) {
      if (world.blockAt(eye.blockX(), eye.blockY() + above, eye.blockZ()).isAir()) {
        return false;
      }
    }
    return true;
  }

  private boolean threat(PlayerRef player) {
    double square = getConfig().threatRadius * getConfig().threatRadius;
    for (LivingRef read : InsightReads.recent(player, getConfig().readWindowMillis)) {
      if (POISONERS.contains(read.type()) && read.world().equals(player.world())
          && read.location().distanceSquared(player.location()) <= square) {
        return true;
      }
    }
    return false;
  }

  double durationBonus(int level) {
    return Math.max(0D, byLevel(getConfig().durationBonusByLevel, level));
  }

  @ConfigDescription("Discovery reads the hazard ahead and the matching potion you carry is drunk before it lands, lasting longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra potion length at levels 1, 2 and 3, as a share of the brewed length.", impact = "Higher values make the drunk potion last longer.")
    double[] durationBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Milliseconds before the same hazard kind may draw another potion.", impact = "Higher values spend fewer potions.")
    long hazardCooldownMillis = 30_000L;
    @ConfigDoc(value = "Fall damage after Feather Falling that counts as a long fall.", impact = "Lower values drink Slow Falling for shorter drops.")
    double fallDamageTrigger = 6D;
    @ConfigDoc(value = "Blocks of movement ahead scanned for lava and fire.", impact = "Higher values drink earlier.")
    int lookAheadBlocks = 3;
    @ConfigDoc(value = "Horizontal speed in blocks per tick under which you count as standing still for the path scan.", impact = "Higher values ignore slow walking.")
    double minWalkSpeed = 0.03D;
    @ConfigDoc(value = "Share of your air under which drowning counts.", impact = "Higher values drink Water Breathing sooner.")
    double airFraction = 0.5D;
    @ConfigDoc(value = "Blocks above your eyes searched for an air pocket.", impact = "Higher values trust a pocket farther up.")
    int airPocketReach = 4;
    @ConfigDoc(value = "Blocks within which a read poisoner draws Regeneration.", impact = "Higher values drink earlier.")
    double threatRadius = 4D;
    @ConfigDoc(value = "How long a read of a poisoner counts, in milliseconds.", impact = "Higher values remember reads longer.")
    long readWindowMillis = 120_000L;
    @ConfigDoc(value = "Milliseconds after a player fight in which nothing is drunk.", impact = "Higher values keep duels free of auto-drinks.")
    long pvpGateMillis = 10_000L;
  }
}
