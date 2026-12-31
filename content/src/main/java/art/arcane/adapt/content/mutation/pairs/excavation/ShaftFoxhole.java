package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Stealth, first ability: sneaking at the bottom of a Burrow shaft you dug hides you. Mobs that
 * hunt you lose you, and after a short wait you meld into the dark. Climbing out ends it.
 */
public final class ShaftFoxhole extends PairAbility<ShaftFoxhole.Config> {
  private final ShaftLog shafts = new ShaftLog();
  private final Set<UUID> hidden = ConcurrentHashMap.newKeySet();

  public ShaftFoxhole(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().meldDelayTicksByLevel, level) * 50D, 1), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> shafts.put(player, shaft, getConfig().shaftMillis));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      reveal(player);
      return;
    }
    Burrows.Shaft shaft = shafts.inside(player);
    if (shaft == null || !shaft.atBottom(player.location()) || getActiveLevel(player) <= 0) {
      return;
    }
    int delay = byLevel(getConfig().meldDelayTicksByLevel, getActiveLevel(player));
    AdaptApi.scheduler().runEntity(player, () -> {
      Burrows.Shaft still = shafts.inside(player);
      if (still != null && player.isSneaking() && still.atBottom(player.location())) {
        fire(player, null, player.location(), false);
      }
    }, Math.max(1, delay));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && hidden.contains(player.uuid())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (hidden.contains(e.player().uuid()) && shafts.inside(e.player()) == null) {
      reveal(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    reveal(e.player());
    shafts.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!hidden.add(player.uuid())) {
      return Outcome.MISSED;
    }
    StealthVeil.apply(player, getConfig().meldTicks, 0);
    for (EntityRef entity : player.world().nearbyEntities(player.location().position(),
        getConfig().loseRadius, getConfig().loseRadius, getConfig().loseRadius)) {
      if (entity instanceof MobRef mob && mob.target() != null
          && mob.target().uuid().equals(player.uuid())) {
        LoseTarget.drop(mob);
      }
    }
    return Outcome.INSTANT;
  }

  private void reveal(PlayerRef player) {
    if (hidden.remove(player.uuid())) {
      EffectInstance veil = player.effect(StealthFx.hide());
      if (veil != null && veil.amplifier() == 0 && veil.durationTicks() != EffectInstance.INFINITE
          && veil.durationTicks() <= getConfig().meldTicks) {
        player.removeEffect(StealthFx.hide());
      }
    }
  }

  @ConfigDescription("Sneaking at the bottom of your Burrow shaft hides you from hunting mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of sneaking at the bottom before you meld at levels 1, 2 and 3.", impact = "Lower values hide you sooner.")
    int[] meldDelayTicksByLevel = {25, 10, 0};
    @ConfigDoc(value = "Most ticks one meld lasts while you keep still.", impact = "Higher values hide you longer.")
    int meldTicks = 600;
    @ConfigDoc(value = "Blocks around you in which hunting mobs lose you when you meld.", impact = "Higher values shake off mobs from farther away.")
    double loseRadius = 16D;
    @ConfigDoc(value = "Milliseconds a dug shaft counts as your foxhole.", impact = "Higher values let you come back to older shafts.")
    long shaftMillis = 300_000L;
  }
}
