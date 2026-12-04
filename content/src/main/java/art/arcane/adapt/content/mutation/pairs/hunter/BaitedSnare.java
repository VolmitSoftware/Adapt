package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hunter leading Herbalism, second ability: a snare set with wheat, seeds or carrots in your off hand takes one as bait,
 * and passive animals that eat it walk to the snare and are held there.
 */
public final class BaitedSnare extends PairAbility<BaitedSnare.Config> {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id CARROT = Id.minecraft("carrot");
  private static final Set<Id> SEEDS = Set.of(Id.minecraft("wheat_seeds"), Id.minecraft("beetroot_seeds"),
      Id.minecraft("melon_seeds"), Id.minecraft("pumpkin_seeds"));
  private static final Set<String> WHEAT_EATERS = Set.of("cow", "mooshroom", "sheep", "goat");
  private static final Set<String> SEED_EATERS = Set.of("chicken", "parrot");
  private static final Set<String> CARROT_EATERS = Set.of("pig", "rabbit", "horse", "donkey", "mule");
  private final Map<UUID, Integer> snareCounts = new ConcurrentHashMap<>();
  private final List<Bait> baits = new CopyOnWriteArrayList<>();

  public BaitedSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
    setInterval(1000);
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lureRadiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 0), 2);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    ItemRef hand = hand(e);
    if (hand != null && HunterSnares.isSnareItem(hand)) {
      snareCounts.put(e.player().uuid(), hand.amount());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    Integer before = snareCounts.remove(player.uuid());
    ItemRef hand = hand(e);
    int after = hand == null || !HunterSnares.isSnareItem(hand) ? 0 : hand.amount();
    ItemRef bait = player.inventory().offHand();
    if (before == null || after >= before || e.clickedBlock() == null || bait == null || bait.isEmpty()
        || eaters(bait.type()) == null || getActiveLevel(player) <= 0 || HunterKit.stalkers(player) == null) {
      return;
    }
    fire(player, null, e.clickedBlock().location().add(0.5D, 1D, 0.5D), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef bait = player.inventory().offHand();
    Set<String> eaters = bait == null || bait.isEmpty() ? null : eaters(bait.type());
    if (eaters == null || use.at() == null || count(player.uuid()) >= getConfig().maxBaitsPerPlayer
        || baits.size() >= getConfig().maxBaits) {
      return Outcome.MISSED;
    }
    player.inventory().setOffHand(bait.amount() <= 1 ? AdaptApi.platform().host().items().empty()
        : bait.copyWithAmount(bait.amount() - 1));
    bait(player, use.at(), eaters, use.level());
    return Outcome.INSTANT;
  }

  void bait(PlayerRef player, Loc spot, Set<String> eaters, int level) {
    baits.add(new Bait(player.uuid(), spot, eaters, System.currentTimeMillis() + getConfig().baitMillis,
        byLevel(getConfig().lureRadiusByLevel, level), byLevel(getConfig().holdTicksByLevel, level),
        ConcurrentHashMap.newKeySet()));
    BlockRef snare = spot.world() == null ? null : spot.world().blockAt(spot);
    if (snare != null && HunterFidelity.SNARE.is(snare)) {
      HunterFidelity.SNARE.setState(snare, "baited", 1);
      return;
    }
    cue(spot, FxCue.of(HunterPairCues.BAIT_SET), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter.particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.2D, 0.3D, 0.02D, 0D));
  }

  @Override
  public boolean hasTickDemand() {
    return !baits.isEmpty();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Bait bait : baits) {
      if (bait.until() <= now || bait.held().size() >= getConfig().animalsPerBait || bait.spot().world() == null) {
        baits.remove(bait);
        continue;
      }
      AdaptApi.scheduler().runAt(bait.spot(), () -> lure(bait));
    }
  }

  private void lure(Bait bait) {
    double radius = bait.radius();
    int lured = 0;
    for (EntityRef entity : bait.spot().world().nearbyEntities(bait.spot().position(), radius, radius / 2D, radius)) {
      if (lured >= getConfig().animalsPerBait) {
        return;
      }
      if (!(entity instanceof MobRef animal) || animal.isDead() || !bait.eaters().contains(animal.type().path())
          || bait.held().contains(animal.uuid())) {
        continue;
      }
      lured++;
      if (animal.location().distanceSquared(bait.spot()) <= getConfig().holdRadius * getConfig().holdRadius) {
        bait.held().add(animal.uuid());
        AdaptApi.scheduler().runEntity(animal, () -> hold(animal, bait.holdTicks()));
      } else {
        AdaptApi.scheduler().runEntity(animal, () -> animal.pathTo(bait.spot(), 1D));
      }
    }
  }

  private void hold(MobRef animal, int ticks) {
    animal.stopPathing();
    AdaptAttributeService.get().applyTimed(animal, getId().toString(), "bait", Attributes.MOVEMENT_SPEED, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    cue(animal.location(), FxCue.of(HunterPairCues.BAIT_TAKE), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, null, (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 4, 0.3D));
  }

  private int count(UUID owner) {
    int count = 0;
    for (Bait bait : baits) {
      count += bait.owner().equals(owner) ? 1 : 0;
    }
    return count;
  }

  private static ItemRef hand(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() == null) {
      return null;
    }
    return e.hand() == Hand.OFF_HAND ? e.player().inventory().offHand() : e.player().inventory().mainHand();
  }

  /** The animals that eat {@code bait}, or null when it is no bait. */
  static Set<String> eaters(Id bait) {
    if (WHEAT.equals(bait)) {
      return WHEAT_EATERS;
    }
    if (CARROT.equals(bait)) {
      return CARROT_EATERS;
    }
    return SEEDS.contains(bait) ? SEED_EATERS : null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    baits.removeIf((Bait bait) -> bait.owner().equals(e.player().uuid()));
  }

  @Override
  public void unregister() {
    baits.clear();
    super.unregister();
  }

  private record Bait(UUID owner, Loc spot, Set<String> eaters, long until, double radius, int holdTicks,
                      Set<UUID> held) {
  }

  @ConfigDescription("A snare set with bait in your off hand draws the animals that eat it and holds them there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far animals smell the bait at levels 1, 2 and 3, in blocks.", impact = "Higher values draw animals from farther away.")
    double[] lureRadiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "How long a lured animal is held at levels 1, 2 and 3, in ticks.", impact = "Higher values hold animals longer.")
    int[] holdTicksByLevel = {200, 400, 600};
    @ConfigDoc(value = "How close to the snare an animal is held, in blocks.", impact = "Higher values hold animals farther from the snare.")
    double holdRadius = 1.6D;
    @ConfigDoc(value = "How long bait keeps drawing animals, in milliseconds.", impact = "Higher values keep baited snares working longer.")
    long baitMillis = 120_000L;
    @ConfigDoc(value = "Animals one bait draws and holds.", impact = "Higher values catch more animals per bait.")
    int animalsPerBait = 3;
    @ConfigDoc(value = "Baited snares one player may have at once.", impact = "Higher values allow more baited snares.")
    int maxBaitsPerPlayer = 4;
    @ConfigDoc(value = "Baited snares on the server at once.", impact = "Lower values bound the work of luring.")
    int maxBaits = 64;
  }
}
