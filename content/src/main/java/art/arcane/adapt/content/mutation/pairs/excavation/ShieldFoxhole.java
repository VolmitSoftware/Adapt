package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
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
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Excavation leading Blocking, third ability: a Burrow dug with a shield in the off hand makes the shaft a foxhole.
 * While you stand in it, shots coming down from above are blocked as if your shield were raised.
 */
public final class ShieldFoxhole extends PairAbility<ShieldFoxhole.Config> {
  private final ShaftLog shafts = new ShaftLog();

  public ShieldFoxhole(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isShield(player.inventory().offHand())) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> shafts.put(player, shaft,
          byLevel(getConfig().lastsMillisByLevel, getActiveLevel(player))));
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
    fx(use.player().eyeLocation(), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1F);
    return Outcome.INSTANT;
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
