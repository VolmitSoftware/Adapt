package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.AgilityLadderSlide;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Architect, third ability: Ladder Slide works on scaffolding, looking up to climb it fast and down to
 * slide, and topping out a scaffold column sets more scaffolding above you from your stack.
 */
public final class ScaffoldClimber extends PairAbility<ScaffoldClimber.Config> {
  private static final Id CUE_TOP = Id.adapt("agility/scaffold_top");
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");
  private static final double VANILLA_CLIMB = 0.15D;
  private final Map<UUID, Long> toppedAt = playerState();

  public ScaffoldClimber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bamboo"));
    requires(AgilityLadderSlide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().climbSpeedByLevel, level), 1) + "x", 1);
    statLore(v, Format.f(byLevel(getConfig().blocksAddedByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    BlockRef feet = player.world().blockAt(player.location());
    if (!SCAFFOLDING.equals(feet.type()) || player.isFlying() || player.isGliding()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.level(AgilityMoves.ladderSlide(), player) <= 0) {
      return;
    }
    float pitch = player.location().pitch();
    double speed = VANILLA_CLIMB * byLevel(getConfig().climbSpeedByLevel, level);
    boolean kernel = MotionGrant.live() && MotionGrant.of(AgilityMotionIds.KERNEL_LADDER_SLIDE).granted(player.uuid());
    if (pitch <= -getConfig().lookDegrees) {
      if (!kernel) {
        MotionPush.velocity(player, player.velocity().withY(speed));
      }
      player.setFallDistance(0F);
      if (feet.relative(BlockFace.UP).isAir()
          && AgilityMoves.now() - toppedAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) >= getConfig().topOutTicks) {
        fire(player, null, feet.center(), false);
      }
    } else if (!kernel && pitch >= getConfig().lookDegrees && !player.isOnGround()) {
      MotionPush.velocity(player, player.velocity().withY(-speed));
      player.setFallDistance(0F);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    toppedAt.put(player.uuid(), AgilityMoves.now());
    BlockRef top = player.world().blockAt(player.location());
    int added = 0;
    int wanted = byLevel(getConfig().blocksAddedByLevel, use.level());
    for (int step = 1; step <= wanted; step++) {
      BlockRef above = top.relative(0, step, 0);
      if (!above.isAir() || getActiveBlockPlaceLevel(player, above.location()) <= 0
          || player.inventory().removeItem(SCAFFOLDING, 1) < 1) {
        break;
      }
      above.setType(SCAFFOLDING, false);
      added++;
    }
    if (added == 0) {
      return Outcome.MISSED;
    }
    int height = added;
    FxCue climb = new FxCue(CUE_TOP, AgilityMoves.args(this).integer("blocks", height).build());
    cue(top.center(), climb, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, fx -> {
      fx.sound(Sounds.BLOCK_BAMBOO_HIT, 0.7F, 1.2F);
      for (int i = 1; i <= height; i++) {
        fx.particle(Particles.COMPOSTER, 1, i % 2 == 0 ? 0.46 : -0.46, i + 0.4, 0.46, 0, 0);
      }
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Ladder Slide climbs and slides on scaffolding, and topping out sets more scaffolding above you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Scaffold climb and slide speed against vanilla climbing at levels 1, 2 and 3.", impact = "Higher values move you up and down scaffolding faster.")
    double[] climbSpeedByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Scaffolding set above you when you top out, at levels 1, 2 and 3.", impact = "Higher values build the column faster.")
    int[] blocksAddedByLevel = {1, 2, 3};
    @ConfigDoc(value = "Pitch in degrees past which looking up climbs and looking down slides.", impact = "Higher values need a steeper look.")
    double lookDegrees = 30D;
    @ConfigDoc(value = "Least ticks between two top-outs.", impact = "Higher values add scaffolding less often while you climb.")
    long topOutTicks = 10L;
  }
}
