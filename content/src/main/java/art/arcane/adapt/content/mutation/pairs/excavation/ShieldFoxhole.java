package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Excavation leading Blocking, third ability: a Burrow dug with a shield in the off hand makes the shaft a foxhole.
 * While you stand in it, shots coming down from above are blocked as if your shield were raised.
 */
public final class ShieldFoxhole extends PairAbility<ShieldFoxhole.Config> {
  private static final Rgb SHIELD_TINT = new Rgb(170, 200, 230);
  private final ShaftLog shafts = new ShaftLog();

  public ShieldFoxhole(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !BlockingShields.isShield(player.inventory().offHand())) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> {
        long lasts = byLevel(getConfig().lastsMillisByLevel, getActiveLevel(player));
        shafts.put(player, shaft, lasts);
        dome(player, shaft, lasts);
      });
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    Burrows.Shaft shaft = shafts.inside(player);
    if (shaft != null && fromAbove(player, shot) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shafts.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    ExcavationFidelity.cue(this, use.player().eyeLocation().add(0D, 1D, 0D), "shield_foxhole", FxArgs.EMPTY,
        FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(), (FxEmitter fx) -> fx
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1F));
    return Outcome.INSTANT;
  }

  /** A faint shield dome over the shaft mouth for as long as the foxhole holds, where fields are drawn. */
  private static void dome(PlayerRef player, Burrows.Shaft shaft, long lastsMillis) {
    FieldPort fields = FieldPort.current();
    if (!fields.available()) {
      return;
    }
    Loc mouth = new Loc(player.world(), shaft.x() + 0.5D, shaft.topY() + 1D, shaft.z() + 0.5D);
    fields.open(mouth, FieldSpec.builder(AdaptIds.EntityStyles.FIELD, 1.2D)
        .shape(FieldSpec.Shape.DOME, 0.8D)
        .lifetimeTicks((int) Math.max(1L, lastsMillis / 50L))
        .owner(player)
        .args(FxArgs.builder().id("look", AdaptIds.Cues.EXCAVATION_FOXHOLE_DOME).color("tint", SHIELD_TINT).build())
        .build());
  }

  /** A shot falling into the shaft, or fired from higher than the shaft's lip. */
  private static boolean fromAbove(PlayerRef player, ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    double eye = player.eyeLocation().y();
    return shot.velocity().y() < 0D || shot.location().y() > eye || (shooter != null && shooter.location().y() > eye);
  }

  @ConfigDescription("A Burrow dug with a shield in the off hand blocks shots from above while you stand in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds the foxhole holds at levels 1, 2 and 3.", impact = "Higher values keep you covered longer.")
    long[] lastsMillisByLevel = {6000L, 9000L, 12000L};
  }
}
