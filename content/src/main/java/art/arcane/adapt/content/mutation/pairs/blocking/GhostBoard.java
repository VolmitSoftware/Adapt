package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Stealth, third ability: a ghostly buffer of absorption, as Ghost's Armor gives, refills quietly
 * while you hold your shield up. Hits the shield stops never reset it; only an unblocked hit pauses the refill.
 */
public final class GhostBoard extends PairAbility<GhostBoard.Config> {
  private final Map<UUID, Long> paused = playerState();

  public GhostBoard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    setInterval(1000);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().refillPerSecondByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().maxBuffer, 0), 2);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> refill(p, now));
      }
    }
  }

  private void refill(PlayerRef p, long now) {
    int level = getActiveLevel(p);
    if (level <= 0 || !usable() || !p.isBlocking() || !BlockingShields.held(this, p) || now < paused.getOrDefault(p.uuid(), 0L)) {
      return;
    }
    double next = Math.min(getConfig().maxBuffer, p.absorption() + byLevel(getConfig().refillPerSecondByLevel, level));
    if (next > p.absorption()) {
      PairAbsorption.set(this, p, next);
      GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_GHOST_BOARD)
          .value((int) Math.round(100D * next / getConfig().maxBuffer)));
      cue(p.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_GHOST_FILL, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
          .particle(Particles.WHITE_ASH, 1, 0, 0.1D, 0.5D, 0.07D, 0.006D));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && e.finalDamage() > 0D && getActiveLevel(p) > 0
        && !(e instanceof EntityDamageByEntityEvent byEntity && BlockingShields.blocker(this, byEntity) != null)) {
      paused.put(p.uuid(), System.currentTimeMillis() + getConfig().pauseMillis);
      GuardFx.hide(p, BlockingDeclarations.LAYER_GHOST_BOARD);
    }
  }

  @ConfigDescription("A ghostly absorption buffer refills while your shield is up; blocked hits never reset it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption refilled each second while blocking at levels 1, 2 and 3.", impact = "Higher values refill the buffer faster.")
    double[] refillPerSecondByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most absorption the buffer holds.", impact = "Higher values let it soak more.")
    double maxBuffer = 6D;
    @ConfigDoc(value = "Time an unblocked hit pauses the refill, in milliseconds.", impact = "Higher values make getting hit cost more.")
    long pauseMillis = 4_000L;
  }
}
