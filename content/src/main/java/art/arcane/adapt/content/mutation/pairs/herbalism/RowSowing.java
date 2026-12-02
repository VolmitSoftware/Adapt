package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Herbalism leading Architect, second ability: sneak-sowing seeds plants them along the guide of the chalk wand you
 * carry instead of around you, so a long row or a curved bed is planted in one go.
 */
public final class RowSowing extends PairAbility<RowSowing.Config> {
  private Subscription sowHook = Subscription.NONE;

  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id SOUL_SAND = Id.minecraft("soul_sand");
  private static final Rgb GUIDE = new Rgb(120, 200, 90);

  public RowSowing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().tilesByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    sowHook = HerbalismSeedSower.PRESSES.takeover(this, this::sow);
  }

  @Override
  public void unregister() {
    sowHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((e.action() == InteractAction.RIGHT_CLICK_BLOCK || e.action() == InteractAction.RIGHT_CLICK_AIR)
        && e.hand() == Hand.MAIN_HAND && player.isSneaking()
        && BindingRoute.vanilla(player, HerbalismDeclarations.SEED_SOWER) && sow(player)) {
      e.setCancelled(true);
    }
  }

  private boolean sow(PlayerRef player) {
    ItemRef seeds = player.inventory().mainHand();
    if (getActiveLevel(player) <= 0 || seeds == null || seeds.isEmpty() || HerbalismSeedSower.cropType(seeds.type()) == null
        || player.hasCooldown(seeds.type()) || HerbalismParts.level(HerbalismSeedSower.ID, player) <= 0
        || ArchitectChalkLine.plannedWand(player) == null) {
      return false;
    }
    return fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = PairAbility.owned(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    ItemRef seeds = player.inventory().mainHand();
    Id seedType = seeds == null || seeds.isEmpty() ? null : seeds.type();
    Id cropType = seedType == null ? null : HerbalismSeedSower.cropType(seedType);
    if (wand == null || chalk == null || cropType == null || chalk.guide(player, wand).isEmpty()) {
      return Outcome.MISSED;
    }
    Id soil = HerbalismSeedSower.NETHER_WART.equals(cropType) ? SOUL_SAND : FARMLAND;
    int most = byLevel(getConfig().tilesByLevel, use.level());
    WorldRef world = player.world();
    int planted = 0;
    BlockRef previous = null;
    for (Point point : ArchitectChalkFill.path(wand.tool(), wand.plan(), chalk.arcRadiusLimit())) {
      if (planted >= most || !player.inventory().contains(seedType, 1)) {
        break;
      }
      if (point.y() - 1 < world.minHeight() || point.y() + 1 >= world.maxHeight()
          || !world.isChunkLoaded(point.x() >> 4, point.z() >> 4)) {
        continue;
      }
      BlockRef ground = world.blockAt(point.x(), point.y(), point.z());
      if (!soil.equals(ground.type())) {
        ground = ground.relative(0, -1, 0);
      }
      BlockRef crop = ground.relative(0, 1, 0);
      if (!soil.equals(ground.type()) || !crop.isAir() || !canBlockPlace(player, crop.location())
          || !ProtectionProbes.attemptBlockPlaceProbe(player, crop)) {
        continue;
      }
      player.inventory().removeItem(seedType, 1);
      if (HerbalismParts.sowInFlight(this, player, crop, seedType, cropType,
          HerbalismParts.SEED_FLIGHT_TICKS + (planted * 2L), null)) {
        if (previous != null) {
          ExcavationFidelity.line("herbalism-row", player.uuid() + ":" + planted, player, previous.center(),
              crop.center(), GUIDE, getConfig().guideTicks);
        }
      } else {
        crop.setType(cropType, true);
        HerbalismSeedSower.plantFx(this, player, crop);
      }
      previous = crop;
      planted++;
    }
    if (planted <= 0) {
      return Outcome.MISSED;
    }
    player.setCooldown(seedType, getConfig().cooldownTicks);
    HudStatus.cooldown(player, this, getConfig().cooldownTicks * 50L);
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_CROP_PLANT, 0.6F, 1.25F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneak-sowing seeds plants them along the guide of the chalk wand you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most tiles planted along the guide at levels 1, 2 and 3.", impact = "Higher values sow longer rows per click.")
    int[] tilesByLevel = {16, 32, 48};
    @ConfigDoc(value = "Seed cooldown after a row is sown, in ticks.", impact = "Higher values sow rows less often.")
    int cooldownTicks = 20;
    @ConfigDoc(value = "How long the sown guide stays drawn for you, in ticks.", impact = "Higher values keep the row line longer.")
    int guideTicks = 60;
  }
}
