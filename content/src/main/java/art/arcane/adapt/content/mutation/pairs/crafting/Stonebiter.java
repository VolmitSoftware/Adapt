package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Excavation, first ability: a shovel you crafted digs stone like a pickaxe of its tier, at the
 * pickaxe's speed and with its drops, and Landshaper's face carves stone with it. Ores are left to the pickaxe.
 */
public final class Stonebiter extends PairAbility<Stonebiter.Config> {
  private static final String SLOT = "stonebiter";
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  /** Vanilla dig speed of the pickaxe of each tier, before Efficiency. */
  private static final Map<String, Double> PICKAXE_SPEED = Map.of("wooden", 2D, "stone", 4D, "copper", 5D, "iron", 6D,
      "diamond", 8D, "netherite", 9D, "golden", 12D);
  private static final double HASTE_STEP = 0.2D;
  private final Map<UUID, Boolean> boosted = playerState();
  private final Map<UUID, Map<BlockPos, List<ItemRef>>> shafts = playerState();
  private Subscription shaftOpening = Subscription.NONE;
  private Subscription shaftDug = Subscription.NONE;

  public Stonebiter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(bitten(level).size()), 1);
    statLore(v, onOff(level >= getConfig().shaftFromLevel), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    Landshaper.registerSoft(getId(), this::soft);
    shaftOpening = Landshaper.onShaft(getId().toString(), this::opening);
    shaftDug = Landshaper.onFaceDug(getId().toString(), this::dug);
  }

  @Override
  public void unregister() {
    Landshaper.registerSoft(getId(), (PlayerRef player, BlockRef block) -> false);
    shaftOpening.cancel();
    shaftDug.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || level <= 0 || !marked(player) || !bites(e.block().type(), level)) {
      end(player);
      return;
    }
    speed(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    end(e.player());
  }

  /**
   * A shovel cannot harvest stone, so the game drops nothing; the drops a pickaxe of the shovel's tier would give,
   * with the shovel's enchantments, come a tick later once the block is really gone.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.protectionProbe()) {
      return;
    }
    Map<BlockPos, List<ItemRef>> shaft = shafts.get(player.uuid());
    if (shaft != null) {
      shaft.remove(block.pos());
    }
    Id type = block.type();
    int level = getActiveLevel(player);
    if (level <= 0 || !marked(player) || !bites(type, level)) {
      return;
    }
    boolean bonus = BonusBreaks.isActive(player);
    if (!bonus) {
      end(player);
    }
    ItemRef pickaxe = pickaxe(player.inventory().mainHand());
    if (!e.dropItems() || pickaxe == null || player.gameMode() == GameMode.CREATIVE) {
      return;
    }
    List<ItemRef> drops = block.drops(pickaxe, player);
    AdaptApi.scheduler().runAt(block.location(), () -> {
      if (!type.equals(block.type())) {
        drop(block, drops);
      }
    }, 1);
    if (!bonus) {
      fire(player, null, block.location(), false, new Bite(block, type));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Bite bite = context(Bite.class);
    if (bite == null) {
      return Outcome.MISSED;
    }
    BlockRef block = bite.block();
    cue(block.center(), new FxCue(CraftingPairCues.STONEBITER, FxArgs.builder().id("block", bite.type()).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(bite.state()), getConfig().fallbackDust, 0, 0, 0, 0.25D, 0.02D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.35F, 0.7F));
    return Outcome.QUIET;
  }

  /** Landshaper's face and shaft take stone for a marked shovel; the shaft only from {@link Config#shaftFromLevel}. */
  private boolean soft(PlayerRef player, BlockRef block) {
    int level = getActiveLevel(player);
    return level > 0 && marked(player) && bites(block.type(), level) && !XpProvenance.wasPlaced(block)
        && (!player.isSneaking() || level >= getConfig().shaftFromLevel);
  }

  /** A sneak shaft digs through breaks that post no break event, so its stone drops are read now and paid as it digs. */
  private void opening(PlayerRef player, BlockRef top, List<BlockRef> plan, int ticksPerBlock) {
    ItemRef pickaxe = pickaxe(player.inventory().mainHand());
    int level = getActiveLevel(player);
    if (pickaxe == null || level <= 0 || !marked(player) || player.gameMode() == GameMode.CREATIVE) {
      shafts.remove(player.uuid());
      return;
    }
    Map<BlockPos, List<ItemRef>> pending = new ConcurrentHashMap<>();
    for (BlockRef block : plan) {
      if (bites(block.type(), level)) {
        pending.put(block.pos(), block.drops(pickaxe, player));
      }
    }
    if (pending.isEmpty()) {
      shafts.remove(player.uuid());
    } else {
      shafts.put(player.uuid(), pending);
    }
  }

  private void dug(PlayerRef player, List<BlockRef> blocks) {
    Map<BlockPos, List<ItemRef>> pending = shafts.get(player.uuid());
    if (pending == null) {
      return;
    }
    for (BlockRef block : blocks) {
      List<ItemRef> drops = pending.remove(block.pos());
      if (drops != null && block.isAir()) {
        drop(block, drops);
      }
    }
    if (pending.isEmpty()) {
      shafts.remove(player.uuid(), pending);
    }
  }

  private static void drop(BlockRef block, List<ItemRef> drops) {
    for (ItemRef item : drops) {
      if (item != null && !item.isEmpty()) {
        block.world().dropItemNaturally(block.center().position(), item.copy());
      }
    }
  }

  /** The break speed of a pickaxe of the shovel's tier, as a multiplier on the shovel's wrong-tool speed. */
  private void speed(PlayerRef player) {
    ItemRef shovel = player.inventory().mainHand();
    Double tier = PICKAXE_SPEED.get(tier(shovel));
    if (tier == null) {
      return;
    }
    int efficiency = shovel.enchantmentLevel(EFFICIENCY);
    double pickaxe = tier + (efficiency > 0 ? (efficiency * efficiency) + 1D : 0D);
    double factor = pickaxe * getConfig().wrongToolPenalty;
    int ticks = getConfig().speedTicks;
    if (player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED, factor - 1D,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      boosted.put(player.uuid(), false);
      return;
    }
    int amplifier = (int) Math.max(0L, Math.min(getConfig().maxHaste, Math.round((factor - 1D) / HASTE_STEP) - 1L));
    player.addEffect(EffectInstance.of(HASTE, ticks, amplifier).withParticles(false).withIcon(false));
    boosted.put(player.uuid(), true);
  }

  /** The speed is for stone alone, so it ends the moment the player digs anything else or changes item. */
  private void end(PlayerRef player) {
    Boolean haste = boosted.remove(player.uuid());
    if (haste == null) {
      return;
    }
    if (haste) {
      player.removeEffect(HASTE);
    } else {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED);
    }
  }

  private static boolean marked(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    return ItemKinds.isShovel(hand) && Forging.craftedBy(hand, player) && PICKAXE_SPEED.containsKey(tier(hand));
  }

  private static String tier(ItemRef shovel) {
    Id type = shovel.type();
    return type.isMinecraft() && type.path().endsWith("_shovel")
        ? type.path().substring(0, type.path().length() - "_shovel".length()) : "";
  }

  /** The shovel as the pickaxe of its tier, enchantments kept, so Fortune and Silk Touch apply to the stone. */
  private static @Nullable ItemRef pickaxe(ItemRef shovel) {
    String tier = tier(shovel);
    return PICKAXE_SPEED.containsKey(tier) ? shovel.copyAs(Id.minecraft(tier + "_pickaxe")) : null;
  }

  boolean bites(Id type, int level) {
    return type.isMinecraft() && bitten(level).contains(type.path());
  }

  private List<String> bitten(int level) {
    List<String> blocks = new ArrayList<>(getConfig().stoneBlocks);
    if (level >= getConfig().deepFromLevel) {
      blocks.addAll(getConfig().deepBlocks);
    }
    return blocks;
  }

  private record Bite(BlockRef block, Id type) {
    BlockStateRef state() {
      return AdaptApi.platform().host().items().blockState(type);
    }
  }

  @ConfigDescription("A shovel you crafted digs stone like a pickaxe of its tier, and Landshaper carves stone with it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Block ids, without the minecraft prefix, the shovel digs from level 1.", impact = "Adding ids lets the shovel take more stone.")
    List<String> stoneBlocks = new ArrayList<>(List.of("stone", "netherrack"));
    @ConfigDoc(value = "Block ids, without the minecraft prefix, the shovel also digs from the deep level.", impact = "Adding ids lets the shovel take more deep stone.")
    List<String> deepBlocks = new ArrayList<>(List.of("deepslate", "tuff", "calcite", "granite", "diorite", "andesite",
        "basalt", "blackstone", "end_stone"));
    @ConfigDoc(value = "Level from which the deep blocks join.", impact = "Lower values open deep stone sooner.")
    int deepFromLevel = 2;
    @ConfigDoc(value = "Level from which Landshaper's sneak shaft passes through the stone.", impact = "Lower values let shafts sink through stone sooner.")
    int shaftFromLevel = 3;
    @ConfigDoc(value = "How much slower the game breaks a block with a tool that cannot harvest it.", impact = "Match it to the game's wrong-tool rule so the shovel equals the pickaxe.")
    double wrongToolPenalty = 100D / 30D;
    @ConfigDoc(value = "Ticks the stone speed lasts once a dig starts.", impact = "Higher values cover slower digs of hard stone.")
    int speedTicks = 100;
    @ConfigDoc(value = "Highest Haste amplifier used where the break speed attribute is missing.", impact = "Lower values cap the fallback speed.")
    int maxHaste = 255;
    @ConfigDoc(value = "Dust bits of the stone a plain viewer sees per dig.", impact = "Higher values show a thicker puff.")
    int fallbackDust = 4;
  }
}
