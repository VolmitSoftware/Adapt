package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Taming, third ability: with your own parrot close by, hostiles you cannot see are outlined for you
 * while you draw your bow. A parrot riding a shoulder is not an entity the server can see, so the parrot must be out
 * within a few blocks.
 */
public final class SpotterParrot extends PairAbility<SpotterParrot.Config> {
  private static final Id PARROT = Id.minecraft("parrot");
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("ranged_spotter_parrot"), 310);
  private final Map<UUID, Spotting> spotting = new ConcurrentHashMap<>();

  public SpotterParrot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !spotting.isEmpty();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, e.item()) || spotting.containsKey(player.uuid())
        || getActiveLevel(player) <= 0 || !hasParrot(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Spotting gone = spotting.remove(e.player().uuid());
    if (gone != null) {
      gone.outlined().clear();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    spotting.put(use.player().uuid(), new Spotting(use.player(), use.level(), new HashMap<>()));
    AdaptApi.scheduler().runEntity(use.player(), () -> refresh(use.player()), 1L);
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    for (Spotting spot : spotting.values()) {
      AdaptApi.scheduler().runEntity(spot.player(), () -> refresh(spot.player()));
    }
  }

  private void refresh(PlayerRef player) {
    Spotting spot = spotting.get(player.uuid());
    if (spot == null) {
      return;
    }
    ViewerGlowPort glow = ViewerGlowPort.current();
    if (!player.isOnline() || !ShotFilter.launcher(getConfig().launchers, player.activeItem()) || getActiveLevel(player) <= 0 || !hasParrot(player)) {
      spotting.remove(player.uuid());
      for (EntityRef outlined : spot.outlined().values()) {
        glow.unset(LAYER, outlined.uuid(), outlined.entityId(), player);
      }
      return;
    }
    double reach = byLevel(getConfig().reachByLevel, spot.level());
    Map<UUID, EntityRef> now = new HashMap<>();
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (now.size() >= getConfig().maxOutlines) {
        break;
      }
      if (entity instanceof LivingRef hostile && hostile.has(EntityTrait.MONSTER) && !hostile.isDead()
          && hostile.location().distanceSquared(player.location()) <= reach * reach && !player.hasLineOfSight(hostile)) {
        now.put(hostile.uuid(), hostile);
      }
    }
    for (Map.Entry<UUID, EntityRef> was : spot.outlined().entrySet()) {
      if (!now.containsKey(was.getKey())) {
        glow.unset(LAYER, was.getValue().uuid(), was.getValue().entityId(), player);
      }
    }
    for (EntityRef hostile : now.values()) {
      if (!spot.outlined().containsKey(hostile.uuid())) {
        glow.set(LAYER, hostile, player, GlowColor.RED);
      }
    }
    spot.outlined().clear();
    spot.outlined().putAll(now);
  }

  private boolean hasParrot(PlayerRef player) {
    double reach = getConfig().parrotReach;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (PARROT.equals(entity.type()) && player.uuid().equals(entity.tameOwner())) {
        return true;
      }
    }
    return false;
  }

  private record Spotting(PlayerRef player, int level, Map<UUID, EntityRef> outlined) {
  }

  @ConfigDescription("With your own parrot close by, hostiles you cannot see are outlined while you draw your bow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = "Blocks within which hidden hostiles are outlined at levels 1, 2 and 3.", impact = "Higher values reveal hostiles farther away.")
    double[] reachByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Blocks from you within which your parrot must be.", impact = "Higher values let the parrot spot from farther off.")
    double parrotReach = 4D;
    @ConfigDoc(value = "Most hostiles outlined at once.", impact = "Higher values outline more of a crowd.")
    int maxOutlines = 12;
  }
}
