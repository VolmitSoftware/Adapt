package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import java.util.Set;

/** Axes leading Nether, second ability: a Ground Smash on Nether ground sets what it launches alight. */
public final class AshSmash extends PairAbility<AshSmash.Config> {
  private static final Id SOUL_SAND = Id.minecraft("soul_sand");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Set<Id> NETHER_GROUND = Set.of(Id.minecraft("netherrack"), SOUL_SAND,
      Id.minecraft("soul_soil"), Id.minecraft("basalt"), Id.minecraft("polished_basalt"),
      Id.minecraft("smooth_basalt"), Id.minecraft("crimson_nylium"), Id.minecraft("warped_nylium"),
      Id.minecraft("blackstone"));

  private final SmashLanding landing = new SmashLanding(this);

  public AshSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherrack"));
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
    statLore(v, Format.duration(byLevel(getConfig().burnMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash == null) {
      return;
    }
    Id ground = player.world().blockAt(player.location().add(0D, -0.5D, 0D)).type();
    if (!NETHER_GROUND.contains(ground) || !fire(player, null, player.location(), false, new Landed(smash, ground))) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Landed landed = context(Landed.class);
    PlayerRef player = use.player();
    Loc center = use.center();
    if (landed == null) {
      return Outcome.MISSED;
    }
    landing.smash(player, center, landed.smash());
    int burnTicks = (int) (byLevel(getConfig().burnMillisByLevel, use.level()) / 50L);
    int slowTicks = (int) (byLevel(getConfig().slowMillisByLevel, use.level()) / 50L);
    boolean soulSand = SOUL_SAND.equals(landed.ground());
    for (LivingRef target : AxesKit.around(player, center, landed.smash().radius())) {
      if (!canDamageTarget(player, target)) {
        continue;
      }
      target.setFireTicks(Math.max(target.fireTicks(), burnTicks));
      AxesKit.cue(this, target, AxesDeclarations.CUE_EMBER_TRAIL, FxArgs.EMPTY, FxPriority.COMBAT, player, () -> {
      });
      if (soulSand) {
        target.addEffect(EffectInstance.of(SLOWNESS, slowTicks + getConfig().airTicks, getConfig().slowAmplifier));
      }
    }
    AxesKit.cue(this, center, AxesDeclarations.CUE_CINDER_WAVE,
        FxArgs.builder().number("radius", landed.smash().radius()).build(), FxPriority.GAMEPLAY, player,
        () -> {
          GearRigs.crown(this, center, 0.5D, landed.smash().radius(), 0.9D, GearRigs.FIRE, 12, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
          fx(center, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
            .burst(Particles.ASH, 8, 1.2D)
            .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.8F, 0.7F);
        });
    return Outcome.INSTANT;
  }

  private record Landed(SmashLanding.Smash smash, Id ground) {
  }

  @ConfigDescription("A Ground Smash on Nether ground sets launched mobs alight and, on soul sand, slows them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long launched mobs burn at levels 1, 2 and 3, in milliseconds.", impact = "Higher values burn them longer.")
    long[] burnMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "How long mobs launched off soul sand stay slowed after landing at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep them slow longer.")
    long[] slowMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Ticks of slowness added to cover the flight before landing.", impact = "Raise it if the slowness ends before mobs come down.")
    int airTicks = 15;
    @ConfigDoc(value = "Slowness amplifier; 0 is Slowness I.", impact = "Higher values slow them harder.")
    int slowAmplifier = 1;
  }
}
