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
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility.Guard;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Hunter, third ability: hold Bastion Stance for two seconds and mobs that are not close lose track of
 * you, as they do when Vanishing Step turns you unseen.
 */
public final class HideStance extends PairAbility<HideStance.Config> {
  private static final int FADE_TICKS = 60;
  private final Map<UUID, Long> crouched = playerState();

  public HideStance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fern"));
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().closeByLevel, level), 0), 1);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> watch(p, now));
      }
    }
  }

  private void watch(PlayerRef p, long now) {
    if (getActiveLevel(p) <= 0 || !Guard.inStance(p)) {
      crouched.remove(p.uuid());
      return;
    }
    long since = crouched.computeIfAbsent(p.uuid(), (UUID id) -> now);
    if (since > 0L && now - since >= getConfig().holdMillis && fire(p, null, p.location(), false)) {
      crouched.put(p.uuid(), 0L);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    double close = byLevel(getConfig().closeByLevel, use.level());
    double radius = getConfig().searchRadius;
    int dropped = 0;
    for (EntityRef near : p.nearbyEntities(radius, radius, radius)) {
      if (dropped >= getConfig().maxMobs) {
        break;
      }
      if (near instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(p.uuid())
          && mob.location().distanceSquared(p.location()) > close * close) {
        LoseTarget.drop(mob);
        dropped++;
      }
    }
    if (dropped == 0) {
      return Outcome.MISSED;
    }
    GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_FADE).forTicks(FADE_TICKS));
    cue(p.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_HIDE_FADE, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.particle(Particles.SMOKE, 8, 0, 0.3D, 0.5D, 0.3D, 0.01D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Holding Bastion Stance for a moment makes mobs that are not close lose track of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Mobs closer than this many blocks keep after you, at levels 1, 2 and 3.", impact = "Lower values shake off nearer mobs.")
    double[] closeByLevel = {8D, 6D, 4D};
    @ConfigDoc(value = "Time in the stance before mobs lose track, in milliseconds.", impact = "Lower values hide you sooner.")
    long holdMillis = 2_000L;
    @ConfigDoc(value = "Blocks around you mobs are checked in.", impact = "Higher values reach farther mobs.")
    double searchRadius = 32D;
    @ConfigDoc(value = "Most mobs that lose track at once.", impact = "Lower values cap work in large crowds.")
    int maxMobs = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
