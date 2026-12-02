package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Herbalism, first ability: sneaking in tall grass, crops or flowers veils you, so only a mob watching
 * from close range sees you. From level 2 the cover also pulls crop drops to you and sows their seeds on
 * empty farmland nearby.
 */
public final class HedgeHide extends PairAbility<HedgeHide.Config> {
  private static final Map<Id, Id> SEEDS = Map.of(
      Id.minecraft("wheat_seeds"), Id.minecraft("wheat"),
      Id.minecraft("beetroot_seeds"), Id.minecraft("beetroots"),
      Id.minecraft("carrot"), Id.minecraft("carrots"),
      Id.minecraft("potato"), Id.minecraft("potatoes"));
  private static final Set<Id> CROP_DROPS = Set.of(Id.minecraft("wheat"),
      Id.minecraft("wheat_seeds"), Id.minecraft("beetroot"), Id.minecraft("beetroot_seeds"), Id.minecraft("carrot"),
      Id.minecraft("potato"), Id.minecraft("poisonous_potato"), Id.minecraft("melon_slice"), Id.minecraft("pumpkin"),
      Id.minecraft("sweet_berries"), Id.minecraft("nether_wart"));
  private static final Id FARMLAND = Id.minecraft("farmland");

  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();
  private final Cover cover = new Cover();

  public HedgeHide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tall_grass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().concealedBeyondByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() && !cover.holds(player.uuid())) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isSneaking() || !PlantCover.covered(player)
        || Cover.watched(player, 0D, byLevel(getConfig().concealedBeyondByLevel, level))) {
      cover.release(player);
      return;
    }
    cover.hold(player);
    if (level >= getConfig().snatchFromLevel) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      cover.release(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextPulse.remove(e.player().uuid());
    cover.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int pulled = 0;
    for (ItemEntityRef drop : StealthKit.drops(player, getConfig().snatchRange, getConfig().maxItemsPerPulse,
        (ItemEntityRef item) -> CROP_DROPS.contains(item.item().type()) && canSnatchItem(player, item))) {
      ItemRef stack = drop.item().copy();
      Id crop = SEEDS.get(stack.type());
      if (crop != null && sow(player, crop)) {
        pulled++;
        stack.setAmount(stack.amount() - 1);
        if (stack.amount() <= 0) {
          drop.remove();
          continue;
        }
        drop.setItem(stack.copy());
      }
      UnarmedFx.flyIn(stack, drop.location(), player);
      if (safeGiveItem(player, drop, stack)) {
        pulled++;
      }
    }
    if (pulled == 0) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("veil_enter")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.VILLAGER_HAPPY, 3, 0.4D));
    return Outcome.INSTANT;
  }

  private boolean sow(PlayerRef player, Id crop) {
    BlockRef feet = player.world().blockAt(player.location());
    int reach = getConfig().sowReach;
    for (int x = -reach; x <= reach; x++) {
      for (int z = -reach; z <= reach; z++) {
        for (int y = -1; y <= 0; y++) {
          BlockRef soil = feet.relative(x, y - 1, z);
          BlockRef above = soil.relative(0, 1, 0);
          if (FARMLAND.equals(soil.type()) && above.isAir() && canBlockPlace(player, above.location())) {
            above.setType(crop, true);
            return true;
          }
        }
      }
    }
    return false;
  }

  @Override
  public void unregister() {
    nextPulse.clear();
    cover.clear();
    super.unregister();
  }

  @ConfigDescription("Sneaking in plants conceals you from creatures that are not close; from level 2 it pulls and sows crops.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Only a mob watching from within this many blocks sees you while you sneak in plants, at levels 1, 2 and 3.", impact = "Lower values hide you from closer mobs.")
    double[] concealedBeyondByLevel = {6D, 4D, 2D};
    @ConfigDoc(value = "Level from which the cover pulls crop drops and sows their seeds.", impact = "Lower values unlock the harvest sooner.")
    int snatchFromLevel = 2;
    @ConfigDoc(value = "Reach in blocks crop drops are pulled from.", impact = "Higher values pull drops from farther away.")
    double snatchRange = 4D;
    @ConfigDoc(value = "Most drops pulled each pulse.", impact = "Higher values pull bigger piles at once.")
    int maxItemsPerPulse = 8;
    @ConfigDoc(value = "Reach in blocks searched for empty farmland to sow on.", impact = "Higher values sow farther from you.")
    int sowReach = 2;
    @ConfigDoc(value = "Time between two cover pulses while you sneak in plants, in milliseconds.", impact = "Lower values react and pull drops more often but scan more.")
    long pulseMillis = 500L;
  }
}
