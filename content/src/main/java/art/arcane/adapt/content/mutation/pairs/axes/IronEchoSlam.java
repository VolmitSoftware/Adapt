package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Axes leading Golemancy, first ability: your Ground Smash makes your golems nearby slam the ground with you, hitting
 * and launching what stands around each of them for a share of your smash.
 */
public final class IronEchoSlam extends PairAbility<IronEchoSlam.Config> {
  private final SmashLanding landing = new SmashLanding(this);

  public IronEchoSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    SmashLanding.Smash smash = landing.lands(e, level);
    if (smash == null) {
      return;
    }
    boolean golems = !Golems.near(player, player.location(), byLevel(getConfig().rangeByLevel, level)).isEmpty();
    if (!golems || !fire(player, null, player.location(), false, smash)) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SmashLanding.Smash smash = context(SmashLanding.Smash.class);
    if (smash == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    landing.smash(player, use.center(), smash);
    List<LivingRef> golems = Golems.near(player, use.center(), byLevel(getConfig().rangeByLevel, use.level()));
    int slams = Math.min(golems.size(), byLevel(getConfig().golemsByLevel, use.level()));
    SmashLanding.Smash echo = new SmashLanding.Smash(getConfig().golemRadius, smash.damage(), smash.edgeDamage(),
        smash.force(), smash.cooldownMillis()).scaled(byLevel(getConfig().shareByLevel, use.level()));
    for (int i = 0; i < slams; i++) {
      LivingRef golem = golems.get(i);
      AccentPort.current().play(golem, AccentPort.Accent.ARMS_RAISED);
      landing.smash(player, golem.location(), echo);
      AxesKit.cue(this, golem.location(), AxesDeclarations.CUE_GOLEM_SLAM,
          FxArgs.builder().number("radius", getConfig().golemRadius).build(), FxPriority.GAMEPLAY, player,
          () -> {
            GearRigs.shock(this, golem.location(), 0.4D, getConfig().golemRadius, GearRigs.ground(golem.location(), GearRigs.DUST), 10,
                FxKind.AESTHETIC, player, GearRigs.FALLBACK);
            fx(golem.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 0.8F);
          });
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your Ground Smash makes your nearby golems slam the ground too, for a share of its damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most golems that slam with you at levels 1, 2 and 3.", impact = "Higher values bring more golems in.")
    int[] golemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around you golems join from at levels 1, 2 and 3.", impact = "Higher values reach farther golems.")
    double[] rangeByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Share of your smash damage each golem's slam deals at levels 1, 2 and 3.", impact = "Higher values make golem slams hit harder.")
    double[] shareByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Radius of each golem's slam, in blocks.", impact = "Higher values reach more mobs around each golem.")
    double golemRadius = 3D;
  }
}
