package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.kinetics.KineticsShockwave;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Blink at a sprint or land an ender pearl to throw nearby mobs back and brace yourself against knockback and
 * falls.
 */
public final class ArrivalShock extends PairAbility<ArrivalShock.Config> {
  private final KineticsShockwave shockwave = new KineticsShockwave(this);

  public ArrivalShock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_star"));
    needs(PlatformNeed.partialAttribute(Attributes.SAFE_FALL_DISTANCE, "the brace gives no extra safe fall distance"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().braceMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !(RiftMoves.isPearl(e) || (RiftBlinkShifts.blinked(e) && player.isSprinting()))) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    shockwave.release(new KineticsShockwave.Wave(player, player.location(), byLevel(getConfig().radiusByLevel, use.level()),
        getConfig().force, 0D, false, (LivingRef target) -> { }));
    long braceTicks = Math.max(1L, byLevel(getConfig().braceMillisByLevel, use.level()) / 50L);
    if (ShockPort.current().available()) {
      ShockPort.current().shock(player.location(), new ShockSpec(byLevel(getConfig().radiusByLevel, use.level()),
          getConfig().force, 8, player));
    }
    RiftFidelity.layer(player, RiftFidelity.SHELL_LAYER, (int) braceTicks, RiftFidelity.RIFT, (int) braceTicks);
    brace(player, Attributes.KNOCKBACK_RESISTANCE, "knockback", getConfig().knockbackResistance, braceTicks);
    brace(player, Attributes.ARMOR_TOUGHNESS, "toughness", getConfig().toughness, braceTicks);
    brace(player, Attributes.SAFE_FALL_DISTANCE, "fall", getConfig().safeFall, braceTicks);
    return Outcome.INSTANT;
  }

  private void brace(PlayerRef player, Id attribute, String slot, double amount, long ticks) {
    if (player.hasAttribute(attribute)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), slot, attribute, amount,
          AttributeOperation.ADD_VALUE, ticks);
    }
  }

  @ConfigDescription("Blink at a sprint or land an ender pearl to throw nearby mobs back and brace yourself against knockback and falls.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the burst in blocks at levels 1, 2 and 3.", impact = "Higher values throw mobs from farther away.")
    double[] radiusByLevel = {3D, 4D, 4D};
    @ConfigDoc(value = "How long the brace lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you braced longer.")
    long[] braceMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Speed the burst throws mobs away with.", impact = "Higher values throw mobs farther.")
    double force = 1.2D;
    @ConfigDoc(value = "Knockback resistance while braced; 1 ignores all knockback.", impact = "Higher values make you harder to push.")
    double knockbackResistance = 0.6D;
    @ConfigDoc(value = "Armor toughness while braced.", impact = "Higher values soften heavy hits more.")
    double toughness = 4D;
    @ConfigDoc(value = "Extra blocks you can fall without damage while braced.", impact = "Higher values protect longer falls.")
    double safeFall = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
