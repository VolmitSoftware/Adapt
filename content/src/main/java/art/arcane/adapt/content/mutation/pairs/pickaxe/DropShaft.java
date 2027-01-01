package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.axe.AxeMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Kinetics, first ability: breaking the block under your feet keeps breaking the next one as you
 * fall onto it, and the landing is cushioned as if on hay. The shaft stops above lava or water.
 */
public final class DropShaft extends PairAbility<DropShaft.Config> {
  private static final double CUSHIONED_FALL = 0.6D;
  private final Map<UUID, Shaft> shafts = new ConcurrentHashMap<>();

  public DropShaft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef block = e.block();
    Loc feet = player.location();
    if (BonusBreaks.isActive(player) || player.isSneaking() || shafts.containsKey(player.uuid())
        || block.x() != feet.blockX() || block.z() != feet.blockZ() || block.y() != feet.blockY() - 1
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, block.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Shaft shaft = shafts.remove(e.player().uuid());
    if (shaft != null && shaft.task != null) {
      shaft.task.cancel();
    }
    if (shaft != null && shaft.fall != null) {
      shaft.fall.end();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Shaft shaft = new Shaft(byLevel(getConfig().depthByLevel, use.level()), Math.max(20, getConfig().maxTicks));
    shafts.put(player.uuid(), shaft);
    shaft.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, shaft), 2L, 2L,
        () -> shafts.remove(player.uuid(), shaft));
    if (shaft.task == null) {
      shafts.remove(player.uuid(), shaft);
      return Outcome.MISSED;
    }
    shaft.fall = Fx.attach(this, player, new FxCue(PickaxesDeclarations.CUE_SHAFT_FALL,
        FxArgs.builder().integer("ticks", shaft.ticksLeft).build()), FxKind.AESTHETIC, player);
    AxeMotion.grant(player, PickaxesDeclarations.KERNEL_DROP_SHAFT, new MotionTuning(use.level(),
        Map.of("active", 1D, "maxFall", CUSHIONED_FALL)));
    return Outcome.lasting(player, shaft.ticksLeft);
  }

  private void step(PlayerRef player, Shaft shaft) {
    shaft.ticksLeft -= 2;
    player.setFallDistance(player.fallDistance() * (float) getConfig().fallKept);
    Loc feet = player.location();
    BlockRef below = player.world().blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.01D), feet.blockZ());
    if (shaft.left > 0 && !below.isAir() && feet.y() - (below.y() + 1D) < 0.2D && breakable(player, below)) {
      Vec3 floor = below.center().position().subtract(feet.position()).add(0D, -0.45D, 0D);
      cue(feet, new FxCue(PickaxesDeclarations.CUE_SHAFT_CRUMB, FxArgs.builder().id("block", below.type())
              .vector("at", below.center().position()).build()),
          FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .particle(Particles.blockCrack(below.state()), 6, floor.x(), floor.y(), floor.z(), 0.3D, 0.02D));
      if (BonusBreaks.breakBlock(player, below, 1)) {
        shaft.left--;
      } else {
        shaft.left = 0;
      }
    }
    if (shaft.ticksLeft <= 0 || !player.isOnline() || (shaft.left <= 0 && player.isOnGround())) {
      shafts.remove(player.uuid(), shaft);
      shaft.task.cancel();
      if (shaft.fall != null) {
        shaft.fall.end();
      }
      if (player.isOnline() && player.isOnGround()) {
        land(player);
      }
      AxeMotion.grant(player, PickaxesDeclarations.KERNEL_DROP_SHAFT, MotionTuning.ofLevel(0));
    }
  }

  /** The cushioned landing: a low heave of the floor block and a dust ring at the feet. */
  private void land(PlayerRef player) {
    Loc feet = player.location();
    BlockRef floor = player.world().blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.01D), feet.blockZ());
    if (floor.isAir()) {
      return;
    }
    BlockStateRef state = floor.state();
    cue(feet, new FxCue(PickaxesDeclarations.CUE_SHAFT_LAND, FxArgs.builder().id("block", floor.type()).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), 8, 0D, 0.05D, 0D, 0.4D, 0.02D)
            .particle(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.6F), 2, 0D, 0.1D, 0D, 0.3D, 0D)
            .sound(Sounds.BLOCK_WOOL_FALL, 0.7F, 0.8F));
  }

  private boolean breakable(PlayerRef player, BlockRef block) {
    BlockRef under = block.relative(0, -1, 0);
    return block.isSolid() && !block.isLiquid() && !under.isLiquid() && block.hardness() >= 0F
        && block.hardness() <= getConfig().maxHardness && ItemKinds.isPickaxe(player.inventory().mainHand())
        && BonusBreaks.canCharge(player.inventory().mainHand(), 1) && canBlockBreak(player, block.location());
  }

  static final class Shaft {
    int left;
    int ticksLeft;
    TaskHandle task;
    FxAttach fall;

    Shaft(int left, int ticksLeft) {
      this.left = left;
      this.ticksLeft = ticksLeft;
    }
  }

  @ConfigDescription("Breaking the block under your feet keeps breaking the next one as you fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks broken below the first at levels 1, 2 and 3.", impact = "Higher values dig deeper shafts.")
    int[] depthByLevel = {4, 8, 12};
    @ConfigDoc(value = "Ticks a shaft keeps going before it gives up.", impact = "Higher values wait longer for a slow fall.")
    int maxTicks = 80;
    @ConfigDoc(value = "Hardest block the shaft breaks through.", impact = "Higher values let it cut harder stone; obsidian is 50.")
    double maxHardness = 5D;
    @ConfigDoc(value = "Share of fall distance kept each step, so the landing hurts as little as one on hay.", impact = "Lower values make the landing softer.")
    double fallKept = 0.2D;
  }
}
