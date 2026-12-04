package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Rift, first ability: your pets blink to reach their target or catch up with you, and arrive with Rift
 * Resistance.
 */
public final class BlinkingPets extends PairAbility<BlinkingPets.Config> {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private final Map<UUID, Long> blinkedAt = new ConcurrentHashMap<>();

  public BlinkingPets(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    requires(RiftBlink.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blinkByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().petGapMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    blinkedAt.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> watch(player));
      }
    }
  }

  private void watch(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || PetEvents.level(RiftBlink.ID, player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    long gap = byLevel(getConfig().petGapMillisByLevel, level);
    for (LivingRef pet : TamePets.near(player, getConfig().watchRadius)) {
      Long last = blinkedAt.get(pet.uuid());
      if ((last == null || now - last >= gap) && goal(player, pet) != null
          && !AdaptApi.platform().host().animals().isSitting(pet)) {
        fire(player, null, pet.location(), false, pet);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    Loc goal = pet == null ? null : goal(use.player(), pet);
    if (goal == null) {
      return Outcome.MISSED;
    }
    Vec3 path = goal.position().subtract(pet.location().position());
    double distance = Math.min(byLevel(getConfig().blinkByLevel, use.level()), Math.max(0D, path.length() - getConfig().stopShort));
    if (distance < 2D) {
      return Outcome.MISSED;
    }
    Loc landing = standing(pet.location().add(path.normalize().multiply(distance).x(), 0D, path.normalize().multiply(distance).z()));
    if (landing == null) {
      return Outcome.MISSED;
    }
    blinkedAt.put(pet.uuid(), System.currentTimeMillis());
    Loc from = pet.location();
    pet.teleport(landing, TeleportCause.PLUGIN);
    pet.addEffect(EffectInstance.of(RESISTANCE, getConfig().resistanceTicks, 0).withParticles(false));
    GuardFx.cue(this, from.add(0, 0.5D, 0), TamingDeclarations.CUE_RIFT_TEAR,
        FxArgs.builder().vector("to", landing.position()).flag("trail", true).build(), FxPriority.TRANSITION, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.PORTAL, 10, 0.4D));
    PetFx.arrive(landing, TamingDeclarations.CUE_RIFT_TEAR);
    return Outcome.INSTANT;
  }

  /** Where the pet is headed: its target when it is far from it, else you when it lags far behind; null otherwise. */
  private @Nullable Loc goal(PlayerRef player, LivingRef pet) {
    if (pet instanceof MobRef mob && mob.target() != null && !mob.target().isDead()
        && mob.target().location().sameWorld(pet.location())
        && mob.target().location().distanceSquared(pet.location()) > getConfig().targetGap * getConfig().targetGap) {
      return mob.target().location();
    }
    Loc owner = player.location();
    return owner.sameWorld(pet.location()) && owner.distanceSquared(pet.location()) > getConfig().lagGap * getConfig().lagGap
        ? owner : null;
  }

  /** A spot at or up to two blocks above or below {@code at} where the pet can stand, or null. */
  private static @Nullable Loc standing(Loc at) {
    for (int dy : new int[]{0, 1, -1, 2, -2}) {
      Loc spot = at.add(0, dy, 0);
      BlockRef feet = spot.world().blockAt(spot);
      if (feet.isPassable() && !feet.isLiquid() && spot.world().blockAt(spot.add(0, 1, 0)).isPassable()
          && spot.world().blockAt(spot.add(0, -1, 0)).isSolid()) {
        return spot;
      }
    }
    return null;
  }

  @ConfigDescription("Your pets blink toward their target or after you, arriving with Rift Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest blink at levels 1, 2 and 3, in blocks.", impact = "Higher values close more ground.")
    double[] blinkByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Time between two blinks of the same pet at levels 1, 2 and 3, in milliseconds.", impact = "Lower values blink more often.")
    long[] petGapMillisByLevel = {10_000L, 7_000L, 5_000L};
    @ConfigDoc(value = "Distance from its target past which a pet blinks toward it, in blocks.", impact = "Lower values blink sooner.")
    double targetGap = 6D;
    @ConfigDoc(value = "Distance from you past which a pet blinks after you, in blocks. Keep it under 12, where the game already teleports a following pet to you.", impact = "Lower values blink sooner.")
    double lagGap = 8D;
    @ConfigDoc(value = "Blocks a blink stops short of its goal.", impact = "Higher values land the pet farther from the goal.")
    double stopShort = 2D;
    @ConfigDoc(value = "Radius around you in which pets are watched, in blocks.", impact = "Higher values watch farther pets.")
    double watchRadius = 48D;
    @ConfigDoc(value = "Ticks of Resistance a pet arrives with.", impact = "Higher values protect arriving pets longer.")
    int resistanceTicks = 40;
  }
}
