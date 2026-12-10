package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import java.util.List;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Agility leading Pickaxe, first ability: an air dash with a pickaxe in hand smashes the stone in its path and keeps
 * going, each block breaking as a pickaxe would break it and wearing the pickaxe.
 */
public final class BreachingDash extends PairAbility<BreachingDash.Config> {
  private static final Id CUE = Id.adapt("agility/breaching_dash");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);

  public BreachingDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand());
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 thrown = AgilityMoves.thrown(player).withY(0D);
    if (thrown.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    new Breach(player, thrown.normalize(), byLevel(getConfig().blocksByLevel, use.level())).step();
    return Outcome.INSTANT;
  }

  /** Breaks stone just ahead of a dashing player each tick, keeping the dash's speed, until the budget is spent. */
  private final class Breach {
    private final PlayerRef player;
    private final Vec3 direction;
    private final double speed;
    private int left;
    private int ticks;

    private Breach(PlayerRef player, Vec3 direction, int left) {
      this.player = player;
      this.direction = direction;
      this.speed = player.velocity().withY(0D).length();
      this.left = left;
    }

    private void step() {
      if (left <= 0 || ticks++ > getConfig().sweepTicks || !player.isOnline() || player.isOnGround()
          || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
        return;
      }
      BlockRef ahead = player.world().blockAt(player.location().add(direction.multiply(getConfig().aheadBlocks)));
      boolean broke = false;
      for (BlockRef block : new BlockRef[]{ahead, ahead.relative(0, 1, 0)}) {
        if (left > 0 && smash(block)) {
          left--;
          broke = true;
        }
      }
      if (broke) {
        MotionPush.velocity(player, new Vec3(direction.x() * speed, player.velocity().y(), direction.z() * speed));
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }

    private boolean smash(BlockRef block) {
      ItemRef pick = player.inventory().mainHand();
      if (block.isAir() || block.isLiquid() || !block.isPreferredTool(pick) || block.hardness() < 0F
          || block.hardness() > getConfig().maxHardness || Mutations.farmed(block)
          || getActiveBlockBreakLevel(player, block.location()) <= 0) {
        return false;
      }
      cue(block.center(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).id("block", block.type()).number("dx", direction.x()).number("dz", direction.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(Particles.blockCrack(block.state()), 8, 0D, 0.2D, 0D, 0.3D, 0.05D)
          .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.9F));
      if (!BreakWavePort.current().start(player, List.of(block),
          new BreakWaveSpec(1, 2, (BlockRef broken) -> broken.breakNaturally(pick), null))) {
        block.breakNaturally(pick);
      }
      damageHand(player, 1);
      return true;
    }
  }

  @ConfigDescription("An air dash with a pickaxe smashes through stone in its path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one dash breaks at levels 1, 2 and 3.", impact = "Higher values breach thicker walls.")
    int[] blocksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Hardest block a dash breaks; stone is 1.5, obsidian 50.", impact = "Higher values smash tougher blocks.")
    double maxHardness = 3D;
    @ConfigDoc(value = "How far ahead of you the dash breaks, in blocks.", impact = "Higher values clear the way sooner.")
    double aheadBlocks = 0.9D;
    @ConfigDoc(value = "Ticks after the dash it still breaks blocks.", impact = "Higher values reach further along the dash.")
    int sweepTicks = 10;
  }
}
