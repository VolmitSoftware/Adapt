package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.sword.SwordsCrimsonCyclone;

/**
 * Swords leading Seaborne, first ability: a Crimson Cyclone slash in water or rain drags the creatures around you in,
 * and its bleed runs longer on wet targets.
 */
public final class WhirlpoolCyclone extends PairAbility<WhirlpoolCyclone.Config> {
  private final LungeHelpers.SlashClock slashes = new LungeHelpers.SlashClock();
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double dealt) -> {
  });

  public WhirlpoolCyclone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    requires(TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pullRadiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().bleedScaleByLevel, level), 2) + "x", 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null && LungeHelpers.wet(attacker) && slashes.released(e, attacker)) {
      fire(attacker, combat.target(), combat.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    slashes.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    if (primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    int pulled = 0;
    Vec3 to = player.location().position();
    for (LivingRef mob : SwordsKit.around(player, player.location(), byLevel(getConfig().pullRadiusByLevel, level))) {
      if (pulled >= getConfig().maxPulled || mob.uuid().equals(primary.uuid()) || !canDamageTarget(player, mob)) {
        continue;
      }
      Vec3 gap = to.subtract(mob.location().position()).withY(0D);
      if (gap.lengthSquared() < 1.0E-6D) {
        continue;
      }
      double distance = Math.sqrt(gap.lengthSquared());
      mob.setVelocity(gap.normalize().multiply(Math.min(getConfig().maxPullSpeed, distance * getConfig().pullSpeedPerBlock))
          .withY(getConfig().pullLift));
      pulled++;
    }
    List<LivingRef> wet = new ArrayList<>();
    if (LungeHelpers.wet(primary)) {
      wet.add(primary);
    }
    for (LivingRef cut : SwordsKit.around(player, primary.location(), SwordsKit.cycloneRadius(player))) {
      if (!cut.uuid().equals(primary.uuid()) && canDamageTarget(player, cut) && LungeHelpers.wet(cut)) {
        wet.add(cut);
      }
    }
    long extraMillis = Math.round((byLevel(getConfig().bleedScaleByLevel, level) - 1D) * getConfig().slashBleedMillis);
    int pulses = extraMillis > 0L ? SwordBleed.procCount(extraMillis) : 0;
    if (pulses > 0) {
      for (LivingRef target : wet) {
        AdaptApi.scheduler().runEntity(target, () -> bleed.start(target, player, getConfig().bleedPerPulse, pulses),
            Math.max(1L, getConfig().slashBleedMillis / 50L));
      }
    }
    if (pulled == 0 && (wet.isEmpty() || pulses == 0)) {
      return Outcome.MISSED;
    }
    cue(player.location(), SwordsCrimsonCyclone.cycloneCue(byLevel(getConfig().pullRadiusByLevel, level), 2), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      GearRigs.crown(this, player.location(), byLevel(getConfig().pullRadiusByLevel, level), 0.5D, 1.0D, GearRigs.WATER, 12, FxKind.AESTHETIC, player,
          GearRigs.FALLBACK);
      fx.burst(Particles.BUBBLE, 6, 0.6D)
        .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.7F, 0.9F);
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A crimson slash in water or rain drags creatures in and bleeds wet ones longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you creatures are dragged in from at levels 1, 2 and 3.", impact = "Higher values pull from farther away.")
    double[] pullRadiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "How much longer the slash bleed runs on wet targets at levels 1, 2 and 3, as a multiple.", impact = "Higher values add more bleed time.")
    double[] bleedScaleByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Length of Tempest Flow's slash bleed, in milliseconds; the extra bleed starts when it ends.", impact = "Match this to Tempest Flow's bleedTicks.")
    long slashBleedMillis = 5_000L;
    @ConfigDoc(value = "Damage of each extra bleed pulse.", impact = "Higher values make the longer bleed hurt more.")
    double bleedPerPulse = 0.6D;
    @ConfigDoc(value = "Pull speed per block of distance.", impact = "Higher values drag creatures in harder.")
    double pullSpeedPerBlock = 0.25D;
    @ConfigDoc(value = "Most pull speed.", impact = "Higher values allow harder pulls from far away.")
    double maxPullSpeed = 1.2D;
    @ConfigDoc(value = "Upward speed given with the pull.", impact = "Higher values lift creatures off the ground as they come.")
    double pullLift = 0.2D;
    @ConfigDoc(value = "Most creatures one slash drags in.", impact = "Higher values pull bigger crowds.")
    int maxPulled = 12;
  }
}
