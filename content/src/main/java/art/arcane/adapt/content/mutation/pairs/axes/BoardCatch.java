package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Axes leading Blocking, third ability: a thrown axe that hits a creature bounces back toward you. Raise your shield as
 * it arrives to catch it, which adds a Counter Guard stack and cuts the axe's throw cooldown.
 */
public final class BoardCatch extends PairAbility<BoardCatch.Config> {
  private static final int CATCH_GRACE_TICKS = 3;
  public BoardCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_trapdoor"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/board_catch"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().cooldownCutByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (!(impact.hitEntity() instanceof LivingRef) || getActiveLevel(player) <= 0
        || !player.world().uid().equals(impact.at().world().uid())) {
      return;
    }
    fire(player, null, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact ball = context(AxesKit.Impact.class);
    Loc impact = use.at();
    PlayerRef player = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (ball == null || impact == null || impact.distanceSquared(player.location()) > range * range) {
      return Outcome.MISSED;
    }
    Id held = AxesKit.hold(player, ball.axe());
    if (held == null) {
      return Outcome.MISSED;
    }
    Id axe = ball.axeType();
    int level = use.level();
    long ticks = Math.max(1L, Math.round(Math.ceil(impact.distance(player.location()) / getConfig().returnSpeed)));
    if (!ball.modded()) {
      GearRigs.streak(this, impact, player.location().add(0D, 1D, 0D).position(), GearRigs.STEEL, 0.06D, 8, FxKind.AESTHETIC, player,
          GearRigs.EVERYONE);
    }
    ClientStatePort client = ClientStatePort.current();
    if (ball.modded() && client.renders(player)) {
      client.guardWindow(player, (int) ticks + CATCH_GRACE_TICKS);
    }
    if (!AdaptApi.scheduler().runEntity(player, () -> arrive(player, held, axe, level), ticks)) {
      arrive(player, held, axe, level);
    }
    return Outcome.INSTANT;
  }

  private void arrive(PlayerRef player, Id held, Id axe, int level) {
    boolean caught = player.isBlocking();
    if (!AxesKit.deliver(player, held) || !caught) {
      return;
    }
    GuardStacks.add(player, getConfig().guardCap);
    AxeThrow.scaleCooldown(player, axe, 1D - byLevel(getConfig().cooldownCutByLevel, level));
    AxesKit.cue(this, player.eyeLocation(), AxesDeclarations.CUE_BOARD_CATCH,
        FxArgs.builder().number("stacks", GuardStacks.held(player)).build(), FxPriority.COMBAT, player,
        () -> fx(player.eyeLocation(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .burst(Particles.CRIT, 8, 0.3D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.3F));
  }

  @ConfigDescription("A thrown axe that hits bounces back; raising your shield as it arrives catches it for a Counter Guard stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a hit may be for the axe to bounce back, in blocks, at levels 1, 2 and 3.", impact = "Higher values bring back longer throws.")
    double[] rangeByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of the axe's throw cooldown a catch removes at levels 1, 2 and 3.", impact = "Higher values let you throw again sooner.")
    double[] cooldownCutByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Return speed of the bouncing axe in blocks per tick.", impact = "Higher values bring it back sooner.")
    double returnSpeed = 1D;
    @ConfigDoc(value = "Most Counter Guard stacks catches can build.", impact = "Higher values store more for Axe and Board.")
    int guardCap = 5;
  }
}
