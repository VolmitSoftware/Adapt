package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Nether, first ability: with a wither skeleton skull in the off hand, a fully drawn arrow carries it
 * and bursts where it hits as a Wither Skull Throw skull bursts, using up the skull.
 */
public final class SkullArrow extends PairAbility<SkullArrow.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private record Payload(double strength, boolean explosive) {
  }

  private static final ProjectileMemo<Payload> SKULLS = ProjectileMemo.create();

  public SkullArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !ArrowShots.fullDraw(e)
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Payload payload = SKULLS.get(e.projectile());
    PlayerRef player = payload == null || e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null) {
      return;
    }
    SKULLS.remove(e.projectile());
    Loc at = e.projectile().location();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    if (payload.explosive()) {
      at.world().createExplosion(at.position(), (float) (getConfig().blastPower * payload.strength()), false, false, player);
    }
    double radius = getConfig().witherRadius;
    int ticks = (int) Math.round(getConfig().witherTicks * payload.strength());
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.isDead() && !TargetRules.claimed(living)
          && (living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY)) && TargetRules.harmable(this, player, living)
          && living.location().distanceSquared(at) <= radius * radius && player.hasLineOfSight(living)) {
        living.addEffect(EffectInstance.of(WITHER, ticks, getConfig().witherAmplifier));
      }
    }
    cue(at, FxCue.of(RangedPairCues.SKULL_ARROW), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.SOUL, 12, 0.6D));
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    ItemRef skull = player.inventory().offHand();
    if (shot == null) {
      return Outcome.MISSED;
    }
    boolean explosive = ArrowShots.holds(skull, NetherSkullToss.WITHER_SKELETON_SKULL);
    if (explosive) {
      ArrowShots.tip(ArrowShots.arrow(shot), skull);
    }
    if (explosive && player.gameMode() != GameMode.CREATIVE) {
      skull.setAmount(skull.amount() - 1);
      player.inventory().setOffHand(skull.amount() <= 0 ? AdaptApi.platform().host().items().empty() : skull);
    }
    double strength = byLevel(getConfig().strengthByLevel, use.level());
    SKULLS.set(ArrowShots.arrow(shot), new Payload(explosive ? strength : strength * getConfig().spectralShare, explosive));
    cue(player.location(), new FxCue(RangedPairCues.SKULL_NOCK, FxArgs.builder()
            .vector("direction", player.eyeLocation().direction()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.SMOKE, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A full draw sends a spectral skull that withers monsters around the impact. Carry a wither skeleton skull in your off hand to spend it for a longer, explosive burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fraction of Wither duration on a shot without a physical skull.", impact = "Higher values strengthen the free burst.")
    double spectralShare = 0.6D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of a thrown skull's burst the arrow carries at levels 1, 2 and 3.", impact = "Higher values make the burst stronger.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Explosion power of a full skull burst; it never breaks blocks.", impact = "Higher values blast harder.")
    double blastPower = 1D;
    @ConfigDoc(value = "Blocks around the burst that are withered.", impact = "Higher values wither a wider crowd.")
    double witherRadius = 2.5D;
    @ConfigDoc(value = "Ticks of wither from a full skull burst.", impact = "Higher values wither longer.")
    int witherTicks = 200;
    @ConfigDoc(value = "Wither amplifier, where 1 is Wither II.", impact = "Higher values wither harder.")
    int witherAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
