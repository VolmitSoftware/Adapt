package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Agility leading Rift, second ability: during a slide, the item drops you slide past fly into your ender chest as Void
 * Magnet would pull them.
 */
public final class SlipstreamPocket extends PairAbility<SlipstreamPocket.Config> {
  private static final Id CUE_MOUTH = Id.adapt("agility/slipstream_pocket");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SlipstreamPocket(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onSlide(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    pull(use.player(), byLevel(getConfig().radiusByLevel, use.level()), getConfig().maxTicks);
    return Outcome.INSTANT;
  }

  /** Every few ticks of the slide, moves the item drops in reach into the ender chest. */
  private void pull(PlayerRef player, double radius, int ticksLeft) {
    if (!player.isOnline() || ticksLeft <= 0 || !AgilityMoves.sliding(player)) {
      return;
    }
    for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
      if (!(nearby instanceof ItemEntityRef drop) || !drop.isValid() || !canSnatchItem(player, drop)) {
        continue;
      }
      ItemRef stack = drop.item();
      if (FlyInPort.current().available()) {
        FlyInPort.current().fly(stack, drop.location(), player, FlyInSpec.SINGLE);
      }
      List<ItemRef> left = player.enderChest().addItem(stack.copy());
      if (left.isEmpty()) {
        drop.remove();
      } else {
        drop.setItem(left.get(0));
      }
      cue(drop.location(), AgilityMoves.cue(CUE_MOUTH, this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 3, 0.2D));
    }
    AdaptApi.scheduler().runEntity(player, () -> pull(player, radius, ticksLeft - getConfig().pulseTicks),
        getConfig().pulseTicks);
  }

  @ConfigDescription("Item drops you slide past fly into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pickup radius during a slide at levels 1, 2 and 3, in blocks.", impact = "Higher values sweep up more loot.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Ticks between pickup sweeps during a slide.", impact = "Lower values catch drops sooner but cost more.")
    int pulseTicks = 2;
    @ConfigDoc(value = "Ticks of a slide that are swept at most.", impact = "Higher values sweep longer slides.")
    int maxTicks = 60;
  }
}
