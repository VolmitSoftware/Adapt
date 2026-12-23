package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Kinetics, second ability: a mace smash that lands primes Apex Predator by the height fallen, ready for
 * the next hit, and puts back the wind charge thrown to climb. The smash itself uses at most half the ramp's cap.
 */
public final class StoopingStrike extends PairAbility<StoopingStrike.Config> {
  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");
  private static final Id ARMOR_STAND = Id.minecraft("armor_stand");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  /** Ticks after the smash event in which the damage event still belongs to it. */
  private static final long SMASH_TICKS = 2L;
  /** Tallest column the plain tier draws, in blocks. */
  private static final double MAX_COLUMN = 6D;
  private final Map<UUID, Smash> smashes = playerState();
  private final Map<UUID, Long> thrown = playerState();
  private Subscription limit = Subscription.NONE;
  private Subscription landed = Subscription.NONE;

  public StoopingStrike(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("heavy_core"), Id.minecraft("obsidian")));
    requires(Comet.ID, ApexPredator.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksPerStackByLevel, level), 1), 1);
    statLore(v, getConfig().bigGameMultiplier + "x", 2);
    statLore(v, Format.pc(getConfig().smashRampShare, 0), 3);
    statLore(v, Format.duration(getConfig().refundWindowMillis, 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    limit = ApexPredator.hitStackLimit(this::smashLimit);
    landed = Comet.onSmash(this::smashed);
  }

  @Override
  public void unregister() {
    limit.cancel();
    landed.cancel();
    super.unregister();
  }

  /** The mod loaders post the smash before its damage: remembers the height fallen until that lands. */
  private void smashed(PlayerRef player, LivingRef target) {
    if (AdaptApi.platform().host().family() != PlatformFamily.BUKKIT && getActiveLevel(player) > 0 && requirementsMet(player)) {
      smashes.put(player.uuid(), new Smash(target.uuid(), player.fallDistance(), AdaptApi.clock().tick()));
    }
  }

  /** The smash {@code e} is the hit of, else null. Bukkit posts the smash attempt after the damage, so there the hit itself tells. */
  private @Nullable Smash smash(PlayerRef player, EntityDamageByEntityEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return MACE_SMASH.equals(e.damageType()) && ItemKinds.isMace(player.inventory().mainHand())
          && getActiveLevel(player) > 0 && requirementsMet(player)
          ? new Smash(e.entity().uuid(), player.fallDistance(), AdaptApi.clock().tick()) : null;
    }
    Smash smash = smashes.get(player.uuid());
    return belongs(smash, e) ? smash : null;
  }

  /** The most ramp stacks the smash's own hit uses: half the cap, and no more than the player limit against players. */
  private int smashLimit(PlayerRef player, EntityDamageByEntityEvent e) {
    Smash smash = smash(player, e);
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null || smash == null) {
      return Integer.MAX_VALUE;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    int half = Math.max(1, (int) Math.floor(cap * getConfig().smashRampShare));
    return e.entity() instanceof PlayerRef ? Math.min(half, getConfig().playerSmashStacks) : half;
  }

  private static boolean belongs(@Nullable Smash smash, EntityDamageByEntityEvent e) {
    return smash != null && smash.target().equals(e.entity().uuid())
        && AdaptApi.clock().tick() - smash.tick() <= SMASH_TICKS;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef charge = e.projectile();
    if (!e.isCancelled() && WIND_CHARGE.equals(charge.type()) && charge.shooter() instanceof PlayerRef player
        && getActiveLevel(player) > 0) {
      thrown.put(player.uuid(), AdaptApi.clock().millis());
    }
  }

  /** After the smash's damage resolves, so Apex Predator has used the ramp as it stood. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Smash smash = smash(player, e);
    if (smash == null) {
      return;
    }
    smashes.remove(player.uuid());
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.entity() instanceof LivingRef target)
        || ARMOR_STAND.equals(target.type())) {
      return;
    }
    fire(player, target, null, false, smash);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    Smash smash = context(Smash.class);
    if (smash == null || target == null || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    int stacks = Math.max(1, (int) Math.ceil(smash.fall() / byLevel(config.blocksPerStackByLevel, use.level())));
    if (HunterBigGameHunter.isLargeQuarry(target)) {
      stacks *= config.bigGameMultiplier;
    }
    if (target instanceof PlayerRef) {
      stacks = Math.max(1, (int) Math.ceil(stacks * config.playerShare));
    }
    int ramp = HunterRamp.raise(player, target, stacks);
    if (ramp <= 0) {
      return Outcome.MISSED;
    }
    boolean refunded = refund(player, target);
    Loc at = FxAnchors.contact(target, player.location());
    cue(at, new FxCue(HunterPairCues.STOOPING_STRIKE, FxArgs.builder().number("fall", smash.fall())
            .flag("refund", refunded).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          emitter.line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), at.x(), at.y() + Math.min(MAX_COLUMN, smash.fall()), at.z(), 8)
              .particle(Particles.CRIT, 6, 0D, 0.2D, 0D, 0.3D, 0.1D);
          if (refunded) {
            emitter.sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.3F, 1.4F)
                .sound(Sounds.ENTITY_ITEM_PICKUP, 0.4F, 1.2F);
          }
        });
    addStat(player, "hunter.stooping-strike.smashes", 1);
    if (refunded) {
      addStat(player, "hunter.stooping-strike.refunds", 1);
    }
    return Outcome.QUIET;
  }

  /** Puts back the one wind charge thrown inside the window; never more than were thrown. */
  private boolean refund(PlayerRef player, LivingRef target) {
    Long threw = thrown.get(player.uuid());
    if (threw == null || AdaptApi.clock().millis() - threw > getConfig().refundWindowMillis
        || !player.gameMode().isSurvivalLike() || Mutations.farmed(player, target)) {
      return false;
    }
    thrown.remove(player.uuid(), threw);
    List<ItemRef> spilled = player.inventory().addItem(AdaptApi.platform().host().items().create(WIND_CHARGE, 1));
    for (ItemRef spill : spilled == null ? List.<ItemRef>of() : spilled) {
      player.world().dropItem(player.location().position(), spill);
    }
    return true;
  }

  private record Smash(UUID target, double fall, long tick) {
  }

  @ConfigDescription("A landed mace smash adds Apex Predator stacks for the height you fell, ready for your next hit, and gives back the wind charge you threw to climb.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of fall that earn one Apex Predator stack at levels 1, 2 and 3.", impact = "Lower values give more stacks per smash.")
    double[] blocksPerStackByLevel = {3D, 2.5D, 2D};
    @ConfigDoc(value = "Multiplier on the stacks a smash on big game earns.", impact = "Higher values prime big game faster.")
    int bigGameMultiplier = 2;
    @ConfigDoc(value = "Share of the ramp cap a smash's own hit may use.", impact = "Higher values let smash chains hit harder.")
    double smashRampShare = 0.5D;
    @ConfigDoc(value = "Most ramp stacks a smash on a player uses.", impact = "Higher values make smashes stronger against players.")
    int playerSmashStacks = 2;
    @ConfigDoc(value = "Share of the stacks a smash on a player earns.", impact = "Higher values prime players faster.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "How long after throwing a wind charge a smash still gives it back, in milliseconds.", impact = "Higher values give more time between the climb and the smash.")
    long refundWindowMillis = 5_000L;
  }
}
