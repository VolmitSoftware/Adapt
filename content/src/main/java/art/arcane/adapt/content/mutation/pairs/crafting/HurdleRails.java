package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Crafting leading Agility, second ability: fences, walls and gates you craft are hurdles, and vaulting one you placed
 * carries you farther forward.
 */
public final class HurdleRails extends PairAbility<HurdleRails.Config> {
  private static final KernelGrants PUSH = new KernelGrants(CraftingDeclarations.KERNEL_PUSH);
  private static final int MOST_HURDLES = 512;
  private final Map<UUID, Set<String>> hurdles = playerState();

  public HurdleRails(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
    requires(AgilityVault.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().carryByLevel, level)), 1);
  }

  static boolean isHurdle(Id type) {
    String path = type.path();
    return path.endsWith("_fence") || path.endsWith("_wall") || path.endsWith("_fence_gate");
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && !result.isEmpty() && isHurdle(result.type()) && getActiveLevel(e.player()) > 0) {
      ItemRef stamped = result.copy();
      Forging.stamp(stamped, e.player());
      e.setResult(stamped);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (isHurdle(e.block().type()) && Forging.craftedBy(e.itemInHand(), player) && getActiveLevel(player) > 0) {
      Set<String> placed = hurdles.computeIfAbsent(player.uuid(), (UUID id) -> Collections.newSetFromMap(
          new LinkedHashMap<>(16, 0.75F, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
              return size() > MOST_HURDLES;
            }
          }));
      placed.add(key(e.block()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    Set<String> placed = hurdles.get(player.uuid());
    if (placed == null || placed.isEmpty() || !player.isSprinting() || getActiveLevel(player) <= 0
        || !Parents.learned(player, AgilityVault.ID)) {
      return;
    }
    Loc feet = player.location();
    Vec3 ahead = feet.direction().withY(0).normalize();
    for (int step = 1; step <= 2; step++) {
      BlockRef block = feet.world().blockAt(feet.add(ahead.multiply(step)).blockPos());
      if (placed.contains(key(block))) {
        fire(player, null, feet, false, ahead);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vec3 ahead = context(Vec3.class);
    if (ahead == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double push = byLevel(getConfig().carryByLevel, use.level()) * getConfig().speedPerBlock;
    Vec3 vault = player.velocity().add(ahead.multiply(push));
    if (!PUSH.push(player, vault)) {
      player.setVelocity(vault);
    }
    return Outcome.INSTANT;
  }

  private static String key(BlockRef block) {
    return block.world().uid() + ":" + block.x() + ":" + block.y() + ":" + block.z();
  }

  @ConfigDescription("Fences, walls and gates you craft are hurdles; vaulting one you placed carries you farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra blocks of forward carry at levels 1, 2 and 3.", impact = "Higher values vault farther.")
    int[] carryByLevel = {1, 2, 3};
    @ConfigDoc(value = "Speed added for each block of carry.", impact = "Higher values push harder per block.")
    double speedPerBlock = 0.12D;
  }
}
