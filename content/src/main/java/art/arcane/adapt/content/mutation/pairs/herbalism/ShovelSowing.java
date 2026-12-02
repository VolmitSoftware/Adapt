package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.Aim;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Herbalism leading Excavation, second ability: sneak-sowing seeds on dirt or grass tills it first with the shovel on
 * your hotbar, which pays the durability, and plants the seeds.
 */
public final class ShovelSowing extends PairAbility<ShovelSowing.Config> {
  private Subscription sowHook = Subscription.NONE;

  private static final Set<Id> TILLABLE = Set.of(Id.minecraft("dirt"), Id.minecraft("grass_block"),
      Id.minecraft("coarse_dirt"), Id.minecraft("rooted_dirt"));
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final int HOTBAR_SLOTS = 9;
  private static final int REACH = 3;

  public ShovelSowing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().tilesByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    sowHook = HerbalismSeedSower.PRESSES.takeover(this, (PlayerRef player) -> {
      BlockHit hit = Aim.block(player);
      return hit != null && sow(player, hit.block());
    });
  }

  @Override
  public void unregister() {
    sowHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hand() == Hand.MAIN_HAND && clicked != null
        && player.isSneaking() && BindingRoute.vanilla(player, HerbalismDeclarations.SEED_SOWER) && sow(player, clicked)) {
      e.setCancelled(true);
    }
  }

  private boolean sow(PlayerRef player, @Nullable BlockRef clicked) {
    ItemRef seeds = player.inventory().mainHand();
    if (clicked == null || getActiveLevel(player) <= 0 || !TILLABLE.contains(clicked.type())
        || seeds == null || seeds.isEmpty() || HerbalismSeedSower.cropType(seeds.type()) == null
        || HerbalismSeedSower.NETHER_WART.equals(seeds.type()) || player.hasCooldown(seeds.type())
        || shovelSlot(player.inventory()) < 0 || HerbalismParts.level(HerbalismSeedSower.ID, player) <= 0) {
      return false;
    }
    return fire(player, null, clicked.center(), false, clicked);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef center = context(BlockRef.class);
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef seeds = inventory.mainHand();
    Id seedType = seeds == null || seeds.isEmpty() ? null : seeds.type();
    Id cropType = seedType == null ? null : HerbalismSeedSower.cropType(seedType);
    if (center == null || cropType == null) {
      return Outcome.MISSED;
    }
    int most = byLevel(getConfig().tilesByLevel, use.level());
    int planted = 0;
    for (int ring = 0; ring <= REACH && planted < most; ring++) {
      for (int dx = -ring; dx <= ring && planted < most; dx++) {
        for (int dz = -ring; dz <= ring && planted < most; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) != ring || !inventory.contains(seedType, 1)) {
            continue;
          }
          int slot = shovelSlot(inventory);
          BlockRef soil = center.relative(dx, 0, dz);
          BlockRef crop = soil.relative(0, 1, 0);
          if (slot < 0 || !TILLABLE.contains(soil.type()) || !crop.isAir() || !canBlockPlace(player, soil.location())
              || !ProtectionProbes.attemptBlockPlaceProbe(player, soil)) {
            continue;
          }
          wear(inventory, slot);
          inventory.removeItem(seedType, 1);
          if (!HerbalismParts.sowInFlight(this, player, crop, seedType, cropType,
              HerbalismParts.SEED_FLIGHT_TICKS + (planted * 2L), () -> till(player, soil))) {
            soil.setType(FARMLAND, true);
            crop.setType(cropType, true);
            HerbalismSeedSower.plantFx(this, player, crop);
          }
          planted++;
        }
      }
    }
    if (planted <= 0) {
      return Outcome.MISSED;
    }
    player.setCooldown(seedType, getConfig().cooldownTicks);
    HudStatus.cooldown(player, this, getConfig().cooldownTicks * 50L);
    fx(center.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_HOE_TILL, 0.6F, 1.0F);
    return Outcome.INSTANT;
  }

  /** The cell flattens to farmland with a shovel scrape just before its seed lands. */
  private void till(PlayerRef player, BlockRef soil) {
    if (!TILLABLE.contains(soil.type())) {
      return;
    }
    soil.setType(FARMLAND, true);
    HerbalismFidelity.cue(this, soil.center().add(0D, 0.5D, 0D), "till_scrape", FxArgs.builder().vector("direction", player.location().direction()).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.POOF, 4, 0, 0.3D, 0, 0.3D, 0.01D)
            .sound(Sounds.ITEM_SHOVEL_FLATTEN, 0.5F, 1.1F));
  }

  private static int shovelSlot(PlayerInventoryRef inventory) {
    for (int slot = 0; slot < HOTBAR_SLOTS; slot++) {
      if (ItemKinds.isShovel(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  private static void wear(PlayerInventoryRef inventory, int slot) {
    ItemRef shovel = inventory.item(slot);
    if (shovel.isUnbreakable() || shovel.maxDamage() <= 0) {
      return;
    }
    int damage = shovel.damage() + 1;
    if (damage >= shovel.maxDamage()) {
      inventory.setItem(slot, AdaptApi.platform().host().items().empty());
      return;
    }
    shovel.setDamage(damage);
    inventory.setItem(slot, shovel);
  }

  @ConfigDescription("Sneak-sowing seeds on dirt or grass tills it with your hotbar shovel and plants the seeds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most tiles tilled and sown per click at levels 1, 2 and 3.", impact = "Higher values plant larger patches at once.")
    int[] tilesByLevel = {4, 8, 12};
    @ConfigDoc(value = "Seed cooldown after a patch is sown, in ticks.", impact = "Higher values sow less often.")
    int cooldownTicks = 10;
  }
}
