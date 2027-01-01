package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Discovery, second ability: a mace smash or running spear hit on a species you have Field Notes on
 * ignores part of its armor, counts your notes bonus a second time and outlines that species around you.
 */
public final class StudiedStrike extends PairAbility<StudiedStrike.Config> {
  static final Id CUE = Id.adapt("kinetics/studied_strike");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id PAGE_TURN = Id.minecraft("item.book.page_turn");
  private static final Rgb STUDIED = SkillMaterial.DISCOVERY_GLINT;
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("kinetics/studied_strike"), 40);
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Smashed> smashes = playerState();

  public StudiedStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("target"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().ignoreByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(getConfig().notesFactor, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  /** Paper and the mod loaders post the smash before its hit; remember which creature it was on. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      smashes.put(p.uuid(), new Smashed(e.target().uuid(), AdaptApi.clock().tick()));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.fixed(e) || AbilityDamage.dealing() || e.damage() <= 0D
        || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || getActiveLevel(p) <= 0 || !heavyHit(p, target, e)
        || !DiscoveryFieldNotes.studied(p, target.type()) || !canDamageTarget(p, target)) {
      return;
    }
    fire(p, target, target.location(), Mutations.farmed(p, target), e);
  }

  /** A mace smash, or a spear hit at a run. */
  private boolean heavyHit(PlayerRef p, LivingRef target, EntityDamageByEntityEvent e) {
    ItemRef hand = p.inventory().mainHand();
    if (ItemKinds.isMace(hand)) {
      Smashed smashed = smashes.remove(p.uuid());
      return MACE_SMASH.equals(e.damageType()) || (smashed != null && smashed.target().equals(target.uuid())
          && AdaptApi.clock().tick() - smashed.tick() <= 1L);
    }
    return ItemKinds.isSpear(hand) && KineticsKit.speed(runs, p) >= getConfig().minRunSpeed;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    double bonus = notes == null ? 0D : notes.bonus(p, target.type()) * (getConfig().notesFactor - 1D);
    e.setDamage(e.damage() + bonus);
    CombatMath.pierce(e, byLevel(getConfig().ignoreByLevel, use.level()));
    outline(p, target);
    Loc chest = target.location().add(0D, target.height() * 0.6D, 0D);
    cue(chest, new FxCue(CUE, KineticsKit.args(this)
            .vector("direction", chest.position().subtract(p.eyeLocation().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustBurst(STUDIED, 4, 0.15D, 0.6F)
            .sound(PAGE_TURN, 0.8F, 1.2F));
    return Outcome.QUIET;
  }

  /** Every creature of the struck species near the player, outlined for the player alone. */
  private void outline(PlayerRef p, LivingRef target) {
    double radius = getConfig().outlineRadius;
    Loc at = p.location();
    List<LivingRef> kin = new ArrayList<>();
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && target.type().equals(candidate.type()))) {
      LivingRef living = (LivingRef) entity;
      if (living.isValid() && !living.isDead() && living.location().distanceSquared(at) <= radius * radius
          && kin.size() < getConfig().maxOutlined) {
        kin.add(living);
      }
    }
    int ticks = getConfig().outlineTicks;
    if (KineticsKit.outline(this, p, kin, STUDIED, ticks)) {
      return;
    }
    for (LivingRef living : kin) {
      ViewerGlowPort.current().setFor(LAYER, living, p, STUDIED, ticks);
    }
  }

  /** The creature a smash attempt landed on, and the tick. */
  private record Smashed(UUID target, long tick) {
  }

  @ConfigDescription("Mace smashes and running spear hits on species you have Field Notes on pierce their armor, count your notes twice and outline that species near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the target's armor the hit ignores at levels 1, 2 and 3.", impact = "Higher values land more of the hit through armor.")
    double[] ignoreByLevel = {0.4D, 0.7D, 1.0D};
    @ConfigDoc(value = "How many times your Field Notes bonus for the species counts on the hit.", impact = "Higher values make studied species fall faster.")
    double notesFactor = 2D;
    @ConfigDoc(value = "Least run speed for a spear hit to count, in blocks per tick.", impact = "Higher values need a faster run.")
    double minRunSpeed = 0.12D;
    @ConfigDoc(value = "Reach of the species outline around you, in blocks.", impact = "Higher values show more of the herd.")
    double outlineRadius = 16D;
    @ConfigDoc(value = "Time the outline stays, in ticks.", impact = "Higher values keep the herd marked longer.")
    int outlineTicks = 100;
    @ConfigDoc(value = "Most creatures outlined per hit.", impact = "Higher values mark more of a large herd.")
    int maxOutlined = 24;
  }
}
