package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Rift leading Enchanting, third ability: enchanted tools and armor in reach of your armed Void Magnet are ground to
 * experience before the magnet stores them, as a grindstone would, unless they are Soul Linked. Gear is caught as it
 * drops and when you arm the magnet, one tick ahead of the magnet's own first pulse. Drops someone threw and drops
 * near a recent player death are left alone, so handing gear over or picking up after dying never grinds it.
 */
public final class VoidGrind extends PairAbility<VoidGrind.Config> {
  private static final double SEARCH = 16D;
  private static final int MAX_GRINDS_PER_ARM = 16;
  private Subscription bound = Subscription.NONE;
  private static final int MAX_DEATH_SPOTS = 64;
  private final Deque<DeathSpot> deathSpots = new ConcurrentLinkedDeque<>();

  public VoidGrind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
    requires(RiftVoidMagnet.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    ItemEntityRef item = e.item();
    if (e.isCancelled() || !grindable(item)) {
      return;
    }
    Loc at = e.location();
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), SEARCH, SEARCH, SEARCH),
        (EntityRef candidate) -> candidate instanceof PlayerRef)) {
      PlayerRef player = (PlayerRef) entity;
      if (getActiveLevel(player) > 0 && inReach(player, at)) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, at, false, new Grind(List.of(item))), 1L);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    if (e.keepInventory()) {
      return;
    }
    deathSpots.addLast(new DeathSpot(e.player().location(), System.currentTimeMillis() + getConfig().deathDropGuardMillis));
    while (deathSpots.size() > MAX_DEATH_SPOTS) {
      deathSpots.pollFirst();
    }
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, RiftDeclarations.MAGNET, this::armed);
  }

  @Override
  public void unregister() {
    bound.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && BindingRoute.vanilla(player, RiftDeclarations.MAGNET)) {
      armed(player);
    }
  }

  private void armed(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      AdaptApi.scheduler().runEntity(player, () -> sweep(player), 1L);
    }
  }

  /** Grinds the gear already lying in reach when the magnet is armed. */
  private void sweep(PlayerRef player) {
    RiftEnderStash.Magnet magnet = RiftEnderStash.armedMagnet(player);
    if (magnet == null) {
      return;
    }
    Loc center = player.location();
    double radius = magnet.radius();
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, radius, radius)) {
      return;
    }
    List<ItemEntityRef> found = new ArrayList<>();
    for (EntityRef entity : player.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef item && grindable(item))) {
      found.add((ItemEntityRef) entity);
      if (found.size() >= MAX_GRINDS_PER_ARM) {
        break;
      }
    }
    if (!found.isEmpty()) {
      fire(player, null, center, false, new Grind(found));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Grind grind = context(Grind.class);
    PlayerRef player = use.player();
    if (grind == null) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().shareByLevel, use.level());
    int experience = 0;
    for (ItemEntityRef item : grind.items()) {
      if (!item.isValid() || item.isDead() || !AdaptApi.scheduler().owns(item) || !grindable(item)
          || !inReach(player, item.location()) || !canSnatchItem(player, item)
          || !ProtectionProbes.attemptItemPickup(player, item, 0)) {
        continue;
      }
      experience += (int) Math.round(grindstoneExperience(item.item()) * share);
      RiftFidelity.intoTear(this, item.item().copy(), item.location(), player.eyeLocation().add(0D, -0.5D, 0D)
          .add(player.eyeLocation().direction().withY(0D).multiply(0.6D)), player);
      item.remove();
    }
    if (experience <= 0) {
      return Outcome.MISSED;
    }
    player.giveExp(experience);
    RiftVoidMagnet.pullFx(this, player, experience);
    return Outcome.INSTANT;
  }

  private static boolean inReach(PlayerRef player, Loc at) {
    RiftEnderStash.Magnet magnet = RiftEnderStash.armedMagnet(player);
    Loc here = player.location();
    return magnet != null && at.sameWorld(here) && at.distanceSquared(here) <= magnet.radius() * magnet.radius();
  }

  /** A drop nobody threw holding enchanted gear that a grindstone would strip and that is not Soul Linked. */
  private boolean grindable(ItemEntityRef drop) {
    ItemRef item = drop.item();
    return drop.thrower() == null && !nearDeath(drop.location()) && item != null && !item.isEmpty() && item.maxDamage() > 0 && !EnchantingSoulVault.linked(item)
        && item.enchantments().keySet().stream().anyMatch((Id enchant) -> !EnchantingCurseCleansing.isCurse(enchant));
  }

  /** Whether {@code at} lies where a player died recently, so the drop may be their death loot. */
  private boolean nearDeath(Loc at) {
    long now = System.currentTimeMillis();
    DeathSpot oldest = deathSpots.peekFirst();
    while (oldest != null && oldest.until() < now) {
      deathSpots.remove(oldest);
      oldest = deathSpots.peekFirst();
    }
    double radius = getConfig().deathDropRadius;
    for (DeathSpot spot : deathSpots) {
      if (spot.at().sameWorld(at) && spot.at().distanceSquared(at) <= radius * radius) {
        return true;
      }
    }
    return false;
  }

  /**
   * The experience a grindstone pays on average for stripping {@code item}: half the enchantments' summed minimum
   * enchanting costs, rounded up, plus half of that again for the grindstone's random top-up. The minimum cost is
   * approximated as 1 at the first level and 10 more per level.
   */
  static int grindstoneExperience(ItemRef item) {
    int cost = 0;
    for (Map.Entry<Id, Integer> enchant : item.enchantments().entrySet()) {
      if (!EnchantingCurseCleansing.isCurse(enchant.getKey())) {
        cost += 1 + (10 * Math.max(0, enchant.getValue() - 1));
      }
    }
    int half = (int) Math.ceil(cost / 2D);
    return half + (half / 2);
  }

  private record Grind(List<ItemEntityRef> items) {
  }

  private record DeathSpot(Loc at, long until) {
  }

  @ConfigDescription("Enchanted gear your armed Void Magnet reaches is ground to experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the grindstone's experience paid at levels 1, 2 and 3.", impact = "Higher values pay more experience per ground item.")
    double[] shareByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "Milliseconds after a player dies during which gear near the death spot is never ground.", impact = "Higher values protect death drops for longer.")
    long deathDropGuardMillis = 300_000L;
    @ConfigDoc(value = "Blocks from a recent player death within which gear is never ground.", impact = "Higher values protect scattered death drops better but spare more gear.")
    double deathDropRadius = 8D;
  }
}
