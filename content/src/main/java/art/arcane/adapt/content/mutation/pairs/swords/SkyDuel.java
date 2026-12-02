package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Agility, first ability: sword hits in the air stop your fall for a moment, a few times per airtime,
 * and a sword kill in the air refills your Skyrunner charges so the fight can stay off the ground.
 */
public final class SkyDuel extends PairAbility<SkyDuel.Config> {
  private final Map<UUID, Integer> hovers = new ConcurrentHashMap<>();

  public SkyDuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hoverTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().hoversByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0
        || !airborne(attacker) || resolveMeleeContext(e, ItemKinds::isSword) == null) {
      return;
    }
    fire(attacker, null, attacker.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer != null && getActiveLevel(killer) > 0 && airborne(killer)) {
      fire(killer, null, killer.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!hovers.isEmpty() && e.player().isOnGround()) {
      hovers.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hovers.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(EntityDeathEvent.class) != null) {
      Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      if (skyrunner == null || !skyrunner.isEnabled() || !skyrunner.refreshCharge(player)) {
        return Outcome.MISSED;
      }
      cue(player.location(), FxCue.of(SwordsPairCues.SKY_REFILL), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.END_ROD, 8, 0.4D));
      return Outcome.INSTANT;
    }
    int level = use.level();
    int used = hovers.getOrDefault(player.uuid(), 0);
    if (used >= byLevel(getConfig().hoversByLevel, level)) {
      return Outcome.MISSED;
    }
    hovers.put(player.uuid(), used + 1);
    int ticks = byLevel(getConfig().hoverTicksByLevel, level);
    if (player.velocity().y() < 0D && LungeHelpers.SKY_HOLD.push(player, player.velocity().withY(0D), ticks)) {
      cue(player.location(), FxCue.of(SwordsDeclarations.CUE_SKY_DUEL), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> GearRigs.halo(this, player.location(), Vec3.UP, 0.3D, 1.0D, GearRigs.CLOUD, 7, FxKind.AESTHETIC, player, GearRigs.FALLBACK));
      return Outcome.INSTANT;
    }
    hold(player);
    for (int tick = 1; tick <= ticks; tick++) {
      AdaptApi.scheduler().runEntity(player, () -> hold(player), tick);
    }
    cue(player.location(), FxCue.of(SwordsDeclarations.CUE_SKY_DUEL), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> GearRigs.halo(this, player.location(), Vec3.UP, 0.3D, 1.0D, GearRigs.CLOUD, 7, FxKind.AESTHETIC, player, GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private static void hold(PlayerRef player) {
    if (player.isOnline() && !player.isOnGround() && player.velocity().y() < 0D) {
      player.setVelocity(player.velocity().withY(0D));
    }
  }

  private static boolean airborne(PlayerRef player) {
    return !player.isOnGround() && !player.isFlying() && !player.isGliding() && !player.isSwimming()
        && player.vehicle() == null;
  }

  @ConfigDescription("Sword hits in the air stop your fall a moment; air kills refill Skyrunner charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks one hit holds you in the air at levels 1, 2 and 3.", impact = "Higher values hang you in the air longer.")
    int[] hoverTicksByLevel = {4, 6, 8};
    @ConfigDoc(value = "Hovers per airtime at levels 1, 2 and 3.", impact = "Higher values keep longer air fights going.")
    int[] hoversByLevel = {2, 3, 4};
  }
}
