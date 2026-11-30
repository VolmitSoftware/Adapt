package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityKip;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Rift leading Agility, third ability: after a Void Skin save, your next jump is a stronger Kip-Up launch. */
public final class VoidKip extends PairAbility<VoidKip.Config> {
  private final Map<UUID, Long> armedUntil = new ConcurrentHashMap<>();

  public VoidKip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().launchMultiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && RiftMoves.isVoidSave(e)) {
      armedUntil.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().windowMillisByLevel, level));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    Long until = armedUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (System.currentTimeMillis() > until) {
      armedUntil.remove(player.uuid(), until);
      return;
    }
    if (AgilityKip.eligible(player) && fire(player, null, player.location(), false)) {
      armedUntil.remove(player.uuid(), until);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    armedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    AgilityKip.speedBurst(this, player, 0, Math.max(10, getConfig().speedBurstTicks));
    AgilityKip.push(this, player, look.normalize(),
        getConfig().launchSpeed * byLevel(getConfig().launchMultiplierByLevel, use.level()));
    return Outcome.INSTANT;
  }

  @ConfigDescription("After a Void Skin save, your next jump launches you like a stronger Kip-Up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Kip-Up launch strength multiplier at levels 1, 2 and 3.", impact = "Higher values throw you farther from where you landed.")
    double[] launchMultiplierByLevel = {1.2D, 1.5D, 2D};
    @ConfigDoc(value = "Time after a save in which a jump launches you, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give longer to jump.")
    long[] windowMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Horizontal speed of a plain Kip-Up launch before the multiplier.", impact = "Higher values launch harder at every level.")
    double launchSpeed = 0.5D;
    @ConfigDoc(value = "How long the Kip-Up speed burst lasts after the launch, in ticks.", impact = "Higher values keep the extra speed longer.")
    int speedBurstTicks = 40;
  }
}
