package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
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
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Excavation, third ability: a shovel digs natural stone at the speed of gravel and the stone crumbles
 * to gravel. Landshaper's plane and Erosion take it as soft ground. Ores and placed blocks are never weathered.
 */
public final class WeatheredRock extends PairAbility<WeatheredRock.Config> {
  public static final Id CUE = Id.adapt("chronos/weathered_rock");
  private static final String SLOT = "weathered_rock";
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id GRAVEL = Id.minecraft("gravel");
  private static final double HASTE_STEP = 0.2D;
  private final Map<UUID, Boolean> boosted = playerState();
  private final Set<BlockPos> crumbling = ConcurrentHashMap.newKeySet();

  public WeatheredRock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tuff"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, onOff(true), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    Landshaper.registerSoft(getId(), this::weathers);
  }

  @Override
  public void unregister() {
    Landshaper.registerSoft(getId(), (PlayerRef player, BlockRef block) -> false);
    super.unregister();
  }

  /** True when the player's shovel weathers {@code block}: a listed natural block, dug by a holder. */
  public boolean weathers(PlayerRef player, BlockRef block) {
    return getActiveLevel(player) > 0 && ShovelInHand.resolve(player) != null && listed(block.type())
        && !XpProvenance.wasPlaced(block);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !weathers(player, e.block())) {
      end(player);
      return;
    }
    speed(player, e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    end(e.player());
  }

  /** The game gives a shovel nothing for stone; the weathered drop comes a tick later once the block is gone. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || e.protectionProbe() || !weathers(player, block)) {
      return;
    }
    boolean bonus = BonusBreaks.isActive(player);
    if (!bonus) {
      end(player);
    }
    Id type = block.type();
    Id drop = dropFor(type);
    boolean drops = e.dropItems() && player.gameMode() != GameMode.CREATIVE;
    e.setDropItems(false);
    crumbling.add(block.pos());
    AdaptApi.scheduler().runAt(block.location(), () -> crumbling.remove(block.pos()), 1);
    if (drops) {
      ItemRef item = AdaptApi.platform().host().items().create(drop, 1);
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (!type.equals(block.type())) {
          block.world().dropItemNaturally(block.center().position(), item);
        }
      }, 1);
    }
    if (!bonus) {
      fire(player, null, block.location(), false, block);
    }
  }

  /** Where a platform still drops the rock's own items, the weathered block gives only its weathered drop. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    if (crumbling.remove(e.block().pos())) {
      e.items().clear();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    if (block == null) {
      return Outcome.MISSED;
    }
    cue(block.center(), new FxCue(CUE, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(GRAVEL)),
                getConfig().fallbackDust, 0, 0, 0, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  /** The drop a weathered block crumbles to; gravel unless the config names another. */
  public Id dropFor(Id type) {
    String drop = getConfig().dropFor.get(type.path());
    return drop == null ? GRAVEL : Id.minecraft(drop);
  }

  private boolean listed(Id type) {
    return type.isMinecraft() && getConfig().weatheredBlocks.contains(type.path());
  }

  /**
   * The rock's dig rate raised to the gravel rate of the same shovel. A shovel on rock digs at the bare hand's speed with
   * the wrong tool penalty, so the factor is the shovel's gravel speed times the hardness ratio times that penalty.
   */
  private void speed(PlayerRef player, BlockRef block) {
    ItemRef shovel = ShovelInHand.resolve(player);
    if (shovel == null) {
      return;
    }
    double tool = getConfig().shovelSpeed.getOrDefault(tier(shovel), 1D);
    int efficiency = shovel.enchantmentLevel(EFFICIENCY);
    if (efficiency > 0) {
      tool += (efficiency * efficiency) + 1D;
    }
    double factor = tool * Math.max(0.1D, block.hardness()) / getConfig().gravelHardness * getConfig().wrongToolPenalty;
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

  /** The speed is for rock alone, so it ends the moment the player digs anything else or changes item. */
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

  private static String tier(@Nullable ItemRef shovel) {
    if (shovel == null || shovel.isEmpty()) {
      return "";
    }
    Id type = shovel.type();
    return type.isMinecraft() && type.path().endsWith("_shovel")
        ? type.path().substring(0, type.path().length() - "_shovel".length()) : "";
  }

  @ConfigDescription("A shovel digs natural stone at the speed of gravel and it crumbles to gravel; Landshaper and Erosion take it as soft ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Block ids, without the minecraft prefix, a shovel weathers. Ores, cobblestone and bricks never belong here.", impact = "Adding ids lets the shovel dig more kinds of rock.")
    List<String> weatheredBlocks = new ArrayList<>(List.of("stone", "deepslate", "tuff", "andesite", "diorite", "granite",
        "calcite", "netherrack", "blackstone", "basalt", "end_stone"));
    @ConfigDoc(value = "Block ids, without the minecraft prefix, mapped to the item id they crumble to; any other weathered block drops gravel.", impact = "Changes what weathered rock drops.")
    Map<String, String> dropFor = new LinkedHashMap<>(Map.of("netherrack", "soul_soil", "blackstone", "soul_soil",
        "end_stone", "sand"));
    @ConfigDoc(value = "Vanilla dig speed of each shovel tier on gravel, before Efficiency.", impact = "Higher values dig rock faster with that tier.")
    Map<String, Double> shovelSpeed = new LinkedHashMap<>(Map.of("wooden", 2D, "stone", 4D, "copper", 5D, "iron", 6D,
        "diamond", 8D, "netherite", 9D, "golden", 12D));
    @ConfigDoc(value = "Hardness of gravel, the speed rock is brought to.", impact = "Lower values make rock dig faster.")
    double gravelHardness = 0.6D;
    @ConfigDoc(value = "How much slower the game breaks a block with a tool that cannot harvest it.", impact = "Match it to the game's wrong tool rule so rock digs like gravel.")
    double wrongToolPenalty = 100D / 30D;
    @ConfigDoc(value = "Ticks the rock speed lasts once a dig starts.", impact = "Higher values cover slower digs.")
    int speedTicks = 100;
    @ConfigDoc(value = "Highest Haste amplifier used where the break speed attribute is missing.", impact = "Lower values cap the fallback speed.")
    int maxHaste = 255;
    @ConfigDoc(value = "Dust bits a plain viewer sees per weathered break.", impact = "Higher values show a thicker puff.")
    int fallbackDust = 5;
  }
}
