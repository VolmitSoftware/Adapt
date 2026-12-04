package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Architect leading Herbalism, first ability: Builder's Wand also plants. Aim at farmland, grass or dirt with seeds,
 * saplings or flowers in hand and the wand fills the flat face, one item per spot.
 */
public final class GardenWand extends PairAbility<GardenWand.Config> {
  private static final String CHANNEL = "architect/garden_wand";
  private static final Rgb SPROUT = Rgb.of(0x9BE37A);
  private static final int SPROUT_BASE_TICKS = 6;
  private static final Map<String, String> SEEDS = Map.of("wheat_seeds", "wheat", "carrot", "carrots", "potato", "potatoes",
      "beetroot_seeds", "beetroots", "melon_seeds", "melon_stem", "pumpkin_seeds", "pumpkin_stem", "torchflower_seeds", "torchflower_crop");
  private static final Set<String> SOIL = Set.of("grass_block", "dirt", "coarse_dirt", "podzol", "rooted_dirt", "moss_block", "mud");
  private static final Set<String> FLOWERS = Set.of("dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip",
      "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "fern", "short_grass");

  public GardenWand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().spotsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || e.clickedFace() != BlockFace.UP || getActiveLevel(player) <= 0 || !WandFace.armed(player)) {
      return;
    }
    ItemRef hand = player.inventory().mainHand();
    if (hand == null || hand.isEmpty() || crop(hand.type(), clicked.type()) == null) {
      return;
    }
    if (fire(player, null, clicked.center(), false, e)) {
      e.setUseItem(UseResult.DENY);
      e.setUseBlock(UseResult.DENY);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef clicked = e.clickedBlock();
    ItemRef hand = player.inventory().mainHand();
    Id item = hand.type();
    int side = (int) Math.round((Math.sqrt(byLevel(getConfig().spotsByLevel, use.level())) - 1D) / 2D);
    List<BlockRef> ground = WandFace.around(clicked, BlockFace.UP, side, byLevel(getConfig().spotsByLevel, use.level()),
        (BlockRef block) -> crop(item, block.type()) != null);
    int planted = 0;
    boolean creative = player.gameMode() == GameMode.CREATIVE;
    for (BlockRef soil : ground) {
      if (!creative && hand.amount() <= 0) {
        break;
      }
      BlockRef spot = soil.relative(BlockFace.UP);
      Id crop = crop(item, soil.type());
      if (crop == null || !spot.isAir() || !canBlockPlace(player, spot.location())
          || !ProtectionProbes.attemptBlockPlaceProbe(player, spot)) {
        continue;
      }
      if (ArchitectMarks.renders(player)) {
        BlockStateRef sprout = AdaptApi.platform().host().items().blockState(crop);
        int wait = SPROUT_BASE_TICKS + (int) Math.round(Math.sqrt(soil.center().distanceSquared(clicked.center())) * 2D);
        if (sprout != null) {
          ArchitectMarks.ghost(player, CHANNEL, ArchitectMarks.key(spot), spot.location(), sprout, SPROUT, wait);
        }
        AdaptApi.scheduler().runAt(spot.location(), () -> {
          if (spot.isAir()) {
            spot.setType(crop, true);
          } else if (!creative) {
            player.inventory().addItem(AdaptApi.platform().host().items().create(item, 1));
          }
        }, wait);
      } else {
        spot.setType(crop, true);
      }
      planted++;
      if (!creative) {
        hand.setAmount(hand.amount() - 1);
      }
    }
    if (planted == 0) {
      return Outcome.MISSED;
    }
    player.inventory().setMainHand(hand);
    int sprouts = Math.min(16, planted * 2);
    cue(clicked.center().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.FILL_WAVE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.HAPPY_VILLAGER, sprouts, 1D)
            .sound(Sounds.ITEM_CROP_PLANT, 0.8F, 1.0F));
    return Outcome.INSTANT;
  }

  /** The block {@code item} plants on {@code soil}, or null when it does not grow there. */
  static @Nullable Id crop(Id item, Id soil) {
    String path = item.path();
    String ground = soil.path();
    if (SEEDS.containsKey(path)) {
      return ground.equals("farmland") ? Id.minecraft(SEEDS.get(path)) : null;
    }
    if (path.endsWith("_sapling") || FLOWERS.contains(path)) {
      return SOIL.contains(ground) ? item : null;
    }
    return null;
  }

  @ConfigDescription("Builder's Wand plants seeds, saplings and flowers across the flat ground you aim at.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most spots one fill plants at levels 1, 2 and 3.", impact = "Higher values plant bigger fields at once.")
    int[] spotsByLevel = {9, 25, 49};
  }
}
