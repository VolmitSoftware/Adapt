package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationHeave;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Agility leading Excavation, first ability: a slide on natural soft ground with a shovel in the hotbar dives into it
 * and surfaces up to 6, 9 or 12 blocks along the look, hidden for 15 ticks, and the spot erupts as a Landshaper slam.
 */
public final class Earthswim extends PairAbility<Earthswim.Config> {
  private static final Id CUE = Id.adapt("agility/earthswim");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int SLOWNESS_AMPLIFIER = 1;
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public Earthswim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0 && DiggerKit.shovelSlot(player) >= 0 && DiggerKit.softUnder(player.location());
  }

  private void onSlide(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Loc origin = player.location();
    Vec3 heading = origin.direction().withY(0D);
    if (heading.lengthSquared() <= 1.0E-4D || !DiggerKit.softUnder(origin)) {
      return Outcome.MISSED;
    }
    Loc exit = trace(player, origin, heading.normalize(), (int) byLevel(getConfig().distanceByLevel, level));
    if (exit == null) {
      return Outcome.MISSED;
    }
    Loc arrival = RiftBlink.admitPredicted(this, player, origin, exit);
    if (arrival == null || !RiftBlinkPath.isSafeDestination(arrival, player.height())) {
      return Outcome.MISSED;
    }
    DiggerKit.wear(player, getConfig().shovelCost);
    RiftTeleports.blinking(player, arrival);
    player.teleport(arrival, TeleportCause.PLUGIN);
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    hide(player);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "agility.earthswim.dives", 1);
    Vec3 crossed = arrival.position().subtract(origin.position());
    Id ground = origin.world().blockAt(origin.blockX(), origin.blockY() - 1, origin.blockZ()).type();
    BlockStateRef under = origin.world().blockAt(origin.blockX(), origin.blockY() - 1, origin.blockZ()).state();
    cue(origin, new FxCue(CUE, FxArgs.builder().id("block", ground).number("dx", crossed.x()).number("dz", crossed.z())
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(under), 12, 0D, 0.2D, 0D, 0.4D, 0.08D)
        .line(Particles.blockCrack(under), crossed.x(), crossed.y() + 0.1D, crossed.z(),
            Math.max(2, (int) crossed.withY(0D).length()))
        .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.7F));
    AdaptApi.scheduler().runEntity(player, () -> erupt(player, arrival, level, ground), 1L);
    return Outcome.QUIET;
  }

  /** The farthest standable spot up to {@code distance} along {@code heading} whose whole path is natural soft ground. */
  private @Nullable Loc trace(PlayerRef player, Loc origin, Vec3 heading, int distance) {
    Loc best = null;
    int floor = origin.blockY() - 1;
    for (int step = 1; step <= distance; step++) {
      Vec3 at = origin.position().add(heading.multiply(step));
      int x = (int) Math.floor(at.x());
      int z = (int) Math.floor(at.z());
      Integer found = DiggerKit.floorY(origin.world(), x, z, floor);
      if (found == null) {
        break;
      }
      BlockRef ground = origin.world().blockAt(x, found, z);
      Loc spot = new Loc(origin.world(), x + 0.5D, found + 1D, z + 0.5D, origin.yaw(), origin.pitch());
      if (!DiggerKit.naturalSoft(ground) || !canInteract(player, ground.center()) || !checkRegion(player, spot)) {
        break;
      }
      floor = found;
      if (step >= getConfig().minDistance && RiftBlinkPath.isSafeDestination(spot, player.height())) {
        best = spot;
      }
    }
    return best;
  }

  /** Invisibility and a target veto for the hidden ticks, so the dive reads as lost, not just fast. */
  private void hide(PlayerRef player) {
    int ticks = getConfig().hiddenTicks;
    StealthVeil.apply(player, ticks, 0);
    double reach = getConfig().vetoRadius;
    for (EntityRef nearby : player.nearbyEntities(reach, reach, reach)) {
      if (nearby instanceof MobRef mob) {
        MobGoals.blind(mob, ticks, 0D);
      }
    }
  }

  /** Landshaper's slam as a ring on the surfacing spot: damage, a throw upward and Slowness II. */
  private void erupt(PlayerRef player, Loc at, int level, Id ground) {
    Landshaper shaper = owned(Landshaper.ID, Landshaper.class);
    if (shaper == null || !player.isOnline() || player.isDead()) {
      return;
    }
    double radius = getConfig().radius;
    Vec3 axis = at.direction().withY(0D);
    Vec3 along = axis.lengthSquared() <= 1.0E-4D ? new Vec3(0D, 0D, 1D) : axis.normalize();
    Loc start = at.add(-along.x() * radius, 0D, -along.z() * radius);
    List<LivingRef> found = shaper.targets(player, start, along, radius * 2D, radius, getConfig().maxTargets);
    double damage = byLevel(getConfig().damageByLevel, level);
    int hit = 0;
    for (LivingRef target : found) {
      if (target.location().position().withY(0D).distance(at.position().withY(0D)) > radius
          || getActiveDamageLevel(player, target) <= 0) {
        continue;
      }
      if (ExcavationHeave.heave(player, target, damage, new Vec3(0D, getConfig().lift, 0D), SLOWNESS,
          getConfig().slowTicks, SLOWNESS_AMPLIFIER)) {
        hit++;
      }
    }
    if (hit > 0) {
      addStat(player, "agility.earthswim.eruption-hits", hit);
    }
    cue(at, new FxCue(CUE, FxArgs.builder().id("block", ground).flag("erupt", true)
        .number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.POOF, 6, 0.4D).sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.6F));
  }

  @ConfigDescription("A slide on natural soft ground with a shovel dives under it and surfaces ahead in an eruption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the dive surfaces, in blocks, at levels 1, 2 and 3.", impact = "Higher values tunnel further.")
    double[] distanceByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Shortest dive that still surfaces, in blocks.", impact = "Higher values refuse short dives.")
    int minDistance = 2;
    @ConfigDoc(value = "Ticks you stay invisible and untargetable after diving.", impact = "Higher values leave more time to escape or set up.")
    int hiddenTicks = 15;
    @ConfigDoc(value = "Range in which mobs lose their target while you are hidden, in blocks.", impact = "Higher values drop more hunters.")
    double vetoRadius = 24D;
    @ConfigDoc(value = "Damage the eruption deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Ticks of Slowness II the eruption gives.", impact = "Higher values hold creatures longer.")
    int slowTicks = 60;
    @ConfigDoc(value = "Radius of the eruption, in blocks.", impact = "Higher values catch more creatures around the exit.")
    double radius = 2.5D;
    @ConfigDoc(value = "Upward speed the eruption throws creatures with.", impact = "Higher values throw them higher.")
    double lift = 0.7D;
    @ConfigDoc(value = "Most creatures one eruption can hit.", impact = "Higher values let crowds all take it.")
    int maxTargets = 12;
    @ConfigDoc(value = "Shovel durability one eruption costs.", impact = "Higher values wear the shovel faster.")
    int shovelCost = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
