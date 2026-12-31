package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Axes leading Blocking, first ability: every hit the off-hand shield blocks stores its damage in the axe, and the next
 * axe swing within the window adds a share of the store to the struck creature and to every Sundering Cleave arc
 * target, each taking one more shred stack.
 */
public final class AxeAndBoard extends PairAbility<AxeAndBoard.Config> {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final double DEFAULT_HALF_ARC = 45D;
  private final Map<UUID, Before> incoming = playerState();
  private final Map<UUID, FxAttach> clinging = playerState();
  private final Subscription blocks;

  public AxeAndBoard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    blocks = MirrorGuard.onBlocked(this::blocked);
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    clinging.values().forEach(FxAttach::end);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().releaseShareByLevel, level), 0), 2);
  }

  /** The hit's damage before any shield or guard touches it, kept for the block that may follow. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && !AbilityDamage.dealing() && getActiveLevel(defender) > 0) {
      incoming.put(defender.uuid(), new Before(e.dispatchId(), e.damage()));
    }
  }

  /** A vanilla block, a guard's cancel or a virtual block: the full hit goes into the store. */
  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(defender);
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (level <= 0 || attacker == null || attacker.uuid().equals(defender.uuid())
        || !BlockingShields.isShield(defender.inventory().offHand())
        || !AxesKit.countsAsAxe(defender, defender.inventory().mainHand()) || Mutations.farmed(defender, attacker)) {
      return;
    }
    Before before = incoming.get(defender.uuid());
    double damage = before != null && before.dispatch() == hit.dispatchId() ? before.damage() : hit.damage();
    if (damage <= 0D) {
      return;
    }
    double cap = byLevel(getConfig().capByLevel, level);
    double stored = GuardStacks.store(defender, damage, cap, windowTicks());
    showStore(defender, stored, cap);
    long until = AdaptApi.clock().tick() + windowTicks();
    AdaptApi.scheduler().runEntity(defender, () -> fade(defender, until), windowTicks() + 1L);
  }

  /** A real axe swing Sundering Cleave handled: the store goes to the struck creature and the arc. */
  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    if (cleave.hit().isCancelled() || GuardStacks.held(player) <= 0D || getActiveLevel(player) <= 0) {
      return;
    }
    List<LivingRef> struck = new ArrayList<>();
    struck.add(cleave.primary());
    struck.addAll(cleave.arcTargets());
    fire(player, cleave.primary(), cleave.primary().location(), Mutations.farmed(player, cleave.primary()),
        new Release(struck));
  }

  /** An axe hit by a player who lacks Sundering Cleave releases on the struck creature alone. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || GuardStacks.held(player) <= 0D
        || AxesKit.sunderingCleave(player) != null) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, (ItemRef item) -> AxesKit.countsAsAxe(player, item));
    if (hit != null) {
      fire(player, hit.target(), hit.target().location(), Mutations.farmed(player, hit.target()),
          new Release(List.of(hit.target())));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Release release = context(Release.class);
    PlayerRef player = use.player();
    if (release == null) {
      return Outcome.MISSED;
    }
    double stored = GuardStacks.spend(player);
    endStore(player);
    if (stored <= 0D) {
      return Outcome.MISSED;
    }
    double bonus = stored * byLevel(getConfig().releaseShareByLevel, use.level());
    int hit = 0;
    for (LivingRef target : release.struck()) {
      if (strike(player, target, bonus)) {
        hit++;
      }
    }
    if (hit <= 0) {
      return Outcome.MISSED;
    }
    addStat(player, "axes.axe-and-board.released", (int) Math.round(bonus * hit));
    showRelease(player, stored, hit);
    return Outcome.QUIET;
  }

  /** Lands the released share on one creature after the swing's own damage, with one more shred stack. */
  private boolean strike(PlayerRef player, LivingRef target, double bonus) {
    if (target.isDead() || !target.isValid() || !TargetRules.harmable(this, player, target)) {
      return false;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead() && TargetRules.harmable(this, player, target)) {
        AbilityDamage.deal(target, bonus, player);
        AxesKit.addSunder(player, target, getConfig().releaseShredStacks);
      }
    });
    return true;
  }

  private long windowTicks() {
    return Math.max(1L, getConfig().windowMillis / 50L);
  }

  /** Ends the clinging splinters once a store started at {@code untilTick} has run out unspent. */
  private void fade(PlayerRef player, long untilTick) {
    if (GuardStacks.held(player) <= 0D || AdaptApi.clock().tick() > untilTick) {
      endStore(player);
    }
  }

  private void showStore(PlayerRef player, double stored, double cap) {
    FxArgs args = FxArgs.builder().number("stored", stored).number("cap", cap).integer("ticks", (int) windowTicks()).build();
    FxAttach attach = clinging.get(player.uuid());
    if (attach != null && attach.active()) {
      attach.update(args);
    } else {
      attach = Fx.attach(this, player, new FxCue(AxesDeclarations.CUE_AXE_AND_BOARD, args), FxKind.AESTHETIC, player);
      if (attach.active()) {
        clinging.put(player.uuid(), attach);
      }
    }
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    int chips = Math.max(1, (int) Math.round(getConfig().plainChips * stored / Math.max(1D, cap)));
    Predicate<PlayerRef> audience = GearRigs.audience(attach.active());
    for (PlayerRef viewer : shield.world().players()) {
      if (audience.test(viewer) && viewer.location().distanceSquared(shield) <= getConfig().plainReach * getConfig().plainReach) {
        Fx.now(this, shield, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(viewer)
            .burst(planks(), chips, 0.15D)
            .sound(Sounds.BLOCK_WOOD_PLACE, 0.5F, 1.3F);
      }
    }
  }

  private void endStore(PlayerRef player) {
    FxAttach attach = clinging.remove(player.uuid());
    if (attach != null) {
      attach.end();
    }
  }

  private void showRelease(PlayerRef player, double stored, int struck) {
    double halfArc = halfArc(player);
    FxArgs args = FxArgs.builder().flag("release", true).number("stored", stored).integer("struck", struck)
        .number("span", 2D * halfArc).integer("ticks", getConfig().releaseTicks).build();
    Vec3 look = player.eyeLocation().direction();
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_AXE_AND_BOARD, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          AxeCleaveArc.fallbackArc(fallback, planks(), look, getConfig().plainReleaseReach, halfArc, 14);
          fallback.chord(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 0.9F, Sounds.ENTITY_PLAYER_ATTACK_STRONG, 1.0F, 0.7F);
        });
  }

  /** Sundering Cleave's half arc at the player's level, or its first level's when they lack it. */
  private static double halfArc(PlayerRef player) {
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    SunderingCleave rules = cleave != null ? cleave : PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    return rules == null ? DEFAULT_HALF_ARC : rules.getHalfArcDegrees(Math.max(1, rules.getActiveLevel(player)));
  }

  private static ParticleSpec planks() {
    return Particles.blockCrack(AdaptApi.platform().host().items().blockState(PLANKS));
  }

  /** The damage a hit carried before it was blocked, by dispatch. */
  private record Before(long dispatch, double damage) {
  }

  /** A swing releasing the store on the creatures it struck, the primary first. */
  private record Release(List<LivingRef> struck) {
  }

  @ConfigDescription("Hits you block with a shield are stored in your axe; your next axe swing adds them to the target and every creature in the arc.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most damage stored at levels 1, 2 and 3.", impact = "Higher values let more blocked damage come back.")
    double[] capByLevel = {20D, 30D, 40D};
    @ConfigDoc(value = "Share of the store each struck creature takes on the release at levels 1, 2 and 3.", impact = "Higher values make the release hit harder.")
    double[] releaseShareByLevel = {0.5D, 0.75D, 1.0D};
    @ConfigDoc(value = "How long the store lasts after the last block, in milliseconds.", impact = "Higher values give more time to swing.")
    long windowMillis = 3000L;
    @ConfigDoc(value = "Extra Sundering Cleave shred stacks each released creature takes.", impact = "Higher values break more armor on the release.")
    int releaseShredStacks = 1;
    @ConfigDoc(value = "How long the release swing's chips show, in ticks.", impact = "Visual only.")
    int releaseTicks = 14;
    @ConfigDoc(value = "Wood chips a full store shows to players without the Adapt client.", impact = "Visual only.")
    int plainChips = 8;
    @ConfigDoc(value = "How far away players without the Adapt client see the store chips, in blocks.", impact = "Visual only.")
    double plainReach = 24D;
    @ConfigDoc(value = "Radius of the chip arc players without the Adapt client see on a release, in blocks.", impact = "Visual only.")
    double plainReleaseReach = 2.5D;
  }
}
