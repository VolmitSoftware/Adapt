package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Nether, second ability: bare fists break netherrack and soul ground at a tool's speed. */
public final class RockBreaker extends PairAbility<RockBreaker.Config> {
  private static final Rgb EMBER = new Rgb(255, 106, 42);
  private static final Id NETHERRACK = Id.minecraft("netherrack");
  private static final Set<Id> SOUL_GROUND = Set.of(Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));
  private final Map<UUID, Long> windows = new ConcurrentHashMap<>();

  public RockBreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherrack"));
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || ItemKinds.isItem(player.inventory().mainHand()) || !breaks(block.type())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Long until = windows.get(player.uuid());
    if (until != null && System.currentTimeMillis() < until) {
      speed(player, block.type(), level);
      cue(block.center(), new FxCue(UnarmedDeclarations.cue("stage_spark"), FxArgs.builder()
              .color("tint", EMBER).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          });
      return;
    }
    fire(player, null, block.center(), false, block);
  }

  /**
   * Pays the netherrack a bare hand cannot drop once the break went through: the drop waits a tick and only comes when
   * the block is gone, so a break another plugin cancels pays nothing.
   */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.protectionProbe() || !e.dropItems() || !NETHERRACK.equals(block.type())
        || ItemKinds.isItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runAt(block.location(), () -> {
      if (!NETHERRACK.equals(block.type())) {
        block.world().dropItemNaturally(block.center().position(), AdaptApi.platform().host().items().create(NETHERRACK, 1));
      }
    }, 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    if (block == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    speed(player, block.type(), use.level());
    cue(block.center(), new FxCue(UnarmedDeclarations.cue("stage_spark"), FxArgs.builder()
            .color("tint", EMBER).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        });
    windows.put(player.uuid(), System.currentTimeMillis() + (getConfig().windowTicks * 50L));
    return Outcome.lasting(player, getConfig().windowTicks);
  }

  private void speed(PlayerRef player, Id type, int level) {
    double tool = NETHERRACK.equals(type) ? getConfig().netherrackToolSpeed : getConfig().soulToolSpeed;
    double bonus = Math.max(0D, (tool * byLevel(getConfig().speedShareByLevel, level)) - 1D);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "rock", Attributes.BLOCK_BREAK_SPEED, bonus,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().hasteTicks);
  }

  static boolean breaks(Id type) {
    return NETHERRACK.equals(type) || SOUL_GROUND.contains(type);
  }

  @ConfigDescription("Bare fists break netherrack, soul sand and soul soil at a stone tool's speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a stone tool's speed your fists reach at levels 1, 2 and 3.", impact = "Higher values dig nether stone faster.")
    double[] speedShareByLevel = {0.75D, 1D, 1.5D};
    @ConfigDoc(value = "How many times faster a stone pickaxe breaks netherrack than a bare hand.", impact = "Match it to the game's pickaxe speed and wrong-tool penalty.")
    double netherrackToolSpeed = 13.3D;
    @ConfigDoc(value = "How many times faster a stone shovel breaks soul sand and soul soil than a bare hand.", impact = "Match it to the game's shovel speed.")
    double soulToolSpeed = 4D;
    @ConfigDoc(value = "Ticks the faster digging lasts after each punch.", impact = "Higher values keep the speed between punches.")
    int hasteTicks = 20;
    @ConfigDoc(value = "Ticks one firing keeps the speed working before it fires again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
