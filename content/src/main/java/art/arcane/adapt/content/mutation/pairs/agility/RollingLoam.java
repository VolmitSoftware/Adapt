package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Excavation, second ability: a slide that starts on natural soft ground with a shovel in the hotbar
 * rolls a three wide ridge of topsoil ahead of you for the slide plus a few blocks. Creatures it meets ride its front
 * and are set down at its end, hurt and slowed; players only take a short push.
 */
public final class RollingLoam extends PairAbility<RollingLoam.Config> {
  private static final Id CUE = Id.adapt("agility/rolling_loam");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int SLOWNESS_AMPLIFIER = 1;
  private static final double HALF_WIDTH = 1.5D;
  private static final double REACH_UP = 2D;
  private static final int RIDGE_RISE_TICKS = 3;
  private static final int RIDGE_SINK_TICKS = 4;
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public RollingLoam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_mud"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraLengthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().baseDamageByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().targetsByLevel, level), 0), 3);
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
    Loc origin = player.location();
    Vec3 thrown = AgilityMoves.thrown(player).withY(0D);
    Vec3 heading = thrown.lengthSquared() > 1.0E-4D ? thrown : origin.direction().withY(0D);
    if (heading.lengthSquared() <= 1.0E-4D || !DiggerKit.softUnder(origin)) {
      return Outcome.MISSED;
    }
    double speed = Math.max(getConfig().minSpeed, Math.min(getConfig().maxSpeed, thrown.length()));
    DiggerKit.wear(player, getConfig().shovelCost);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    new Roll(player, heading.normalize(), speed, use.level(), origin).step();
    return Outcome.QUIET;
  }

  /** One ridge: its front, the creatures riding it and what it has left to run. */
  private final class Roll {
    private final PlayerRef player;
    private final Vec3 heading;
    private final Vec3 side;
    private final double speed;
    private final int level;
    private final Loc origin;
    private final Map<UUID, Rider> riders = new LinkedHashMap<>();
    private final Set<UUID> touched = new HashSet<>();
    private double front;
    private double extra = -1D;
    private int floor;
    private int cellX;
    private int cellZ;
    private int ticks;
    private int carried;

    private Roll(PlayerRef player, Vec3 heading, double speed, int level, Loc origin) {
      this.player = player;
      this.heading = heading;
      this.side = new Vec3(-heading.z(), 0D, heading.x());
      this.speed = speed;
      this.level = level;
      this.origin = origin;
      this.floor = origin.blockY() - 1;
      this.cellX = origin.blockX();
      this.cellZ = origin.blockZ();
    }

    private Loc frontAt() {
      Vec3 at = origin.position().add(heading.multiply(front));
      return new Loc(origin.world(), at.x(), floor + 1D, at.z(), origin.yaw(), 0F);
    }

    private void step() {
      if (!player.isOnline() || player.isDead() || ticks++ > getConfig().maxTicks) {
        finish();
        return;
      }
      if (!AgilityMoves.sliding(player) && extra < 0D) {
        extra = byLevel(getConfig().extraLengthByLevel, level);
      }
      if (extra == 0D || !advance()) {
        finish();
        return;
      }
      if (extra > 0D) {
        extra = Math.max(0D, extra - speed);
      }
      sweep();
      carry();
      if (ticks % getConfig().cueEvery == 0) {
        draw(false);
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }

    /** Moves the front on one step, false at a block that is not natural soft ground, a rise, fluid or a claim. */
    private boolean advance() {
      front += speed;
      Vec3 at = origin.position().add(heading.multiply(front));
      int x = (int) Math.floor(at.x());
      int z = (int) Math.floor(at.z());
      if (x == cellX && z == cellZ) {
        return true;
      }
      Integer found = DiggerKit.floorY(origin.world(), x, z, floor);
      if (found == null || found > floor + 1) {
        front -= speed;
        return false;
      }
      BlockRef ground = origin.world().blockAt(x, found, z);
      Loc spot = new Loc(origin.world(), x + 0.5D, found + 1D, z + 0.5D, origin.yaw(), 0F);
      if (!DiggerKit.naturalSoft(ground) || !canInteract(player, ground.center()) || !checkRegion(player, spot)
          || !origin.world().isInsideBorder(spot.position())) {
        front -= speed;
        return false;
      }
      cellX = x;
      cellZ = z;
      floor = found;
      return true;
    }

    /** Takes every creature in the lane the ridge reaches, up to the cap. */
    private void sweep() {
      Loc at = frontAt();
      int cap = (int) byLevel(getConfig().targetsByLevel, level);
      for (EntityRef nearby : at.world().nearbyEntities(at.position(), HALF_WIDTH + 1D, REACH_UP, HALF_WIDTH + 1D)) {
        if (touched.size() >= cap) {
          return;
        }
        if (!(nearby instanceof LivingRef target) || target.uuid().equals(player.uuid()) || target.isDead()
            || touched.contains(target.uuid()) || !inLane(at, target)) {
          continue;
        }
        if (target instanceof PlayerRef victim) {
          if (TargetRules.harmable(RollingLoam.this, player, victim)) {
            touched.add(victim.uuid());
            AbilityDamage.deal(victim, byLevel(getConfig().baseDamageByLevel, level) * getConfig().playerShare, player);
            victim.setVelocity(heading.multiply(getConfig().playerPush).withY(getConfig().playerLift));
          }
          continue;
        }
        if (TargetRules.claimed(target) || !TargetRules.harmable(RollingLoam.this, player, target)
            || getActiveDamageLevel(player, target) <= 0) {
          continue;
        }
        touched.add(target.uuid());
        if (TargetRules.isBoss(target)) {
          ExcavationHeave.heave(player, target, damage(0D), Vec3.ZERO, SLOWNESS, slowTicks(), SLOWNESS_AMPLIFIER);
        } else {
          riders.put(target.uuid(), new Rider(target, front));
        }
      }
    }

    private boolean inLane(Loc at, LivingRef target) {
      Vec3 to = target.location().position().subtract(at.position());
      return Math.abs(to.x() * side.x() + to.z() * side.z()) <= HALF_WIDTH
          && Math.abs(to.x() * heading.x() + to.z() * heading.z()) <= HALF_WIDTH
          && Math.abs(to.y()) <= REACH_UP;
    }

    /** Pulls each rider toward the crest; one that can no longer be moved there is set down where it is. */
    private void carry() {
      Loc crest = frontAt().add(0D, getConfig().crestLift, 0D);
      List<Rider> dropped = new ArrayList<>();
      for (Rider rider : riders.values()) {
        LivingRef target = rider.target;
        if (!target.isValid() || target.isDead()) {
          dropped.add(rider);
          continue;
        }
        if (!canInteract(player, crest) || !checkRegion(player, crest)) {
          setDown(rider, false);
          dropped.add(rider);
          continue;
        }
        Vec3 pull = crest.position().subtract(target.location().position());
        double length = pull.length();
        target.setVelocity(length <= getConfig().pullSpeed ? pull : pull.multiply(getConfig().pullSpeed / length));
      }
      for (Rider rider : dropped) {
        riders.remove(rider.target.uuid());
      }
    }

    private double damage(double blocksCarried) {
      double bonus = Math.min(getConfig().carryBonusMax, Math.floor(blocksCarried * getConfig().carryBonusPerBlock));
      return byLevel(getConfig().baseDamageByLevel, level) + bonus;
    }

    private int slowTicks() {
      return (int) byLevel(getConfig().slowTicksByLevel, level);
    }

    private void setDown(Rider rider, boolean atEnd) {
      LivingRef target = rider.target;
      if (atEnd) {
        Loc down = frontAt();
        if (canInteract(player, down) && checkRegion(player, down)
            && target.location().position().distanceSquared(down.position()) > 1D) {
          target.teleport(down, TeleportCause.PLUGIN);
        }
      }
      if (ExcavationHeave.heave(player, target, damage(front - rider.pickedAt), Vec3.ZERO, SLOWNESS, slowTicks(),
          SLOWNESS_AMPLIFIER)) {
        carried++;
      }
    }

    private void finish() {
      for (Rider rider : new ArrayList<>(riders.values())) {
        if (rider.target.isValid() && !rider.target.isDead()) {
          setDown(rider, true);
        }
      }
      riders.clear();
      if (carried > 0) {
        addStat(player, "agility.rolling-loam.carried", carried);
      }
      draw(true);
    }

    private void draw(boolean end) {
      Loc at = frontAt();
      BlockRef under = at.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
      Id block = under.isAir() ? Id.minecraft("dirt") : under.type();
      cue(at, new FxCue(CUE, FxArgs.builder().id("block", block).number("dx", heading.x())
          .number("dz", heading.z()).flag("end", end).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> {
            fx.particle(Particles.blockCrack(under.state()), end ? 10 : 4, 0D, 0.3D, 0D, 0.5D, 0.05D)
                .sound(end ? Sounds.BLOCK_ROOTED_DIRT_BREAK : Sounds.BLOCK_GRAVEL_BREAK, end ? 1F : 0.4F, end ? 0.6F : 0.9F);
            ridgeStep(at, block);
          });
    }

    /** Plain viewers: three blocks of the ground rise across the lane at the front and sink again. */
    private void ridgeStep(Loc at, Id block) {
      DisplayRig rig = DisplayRig.open(RollingLoam.this, at, 32D, RIDGE_RISE_TICKS + RIDGE_SINK_TICKS + 2, FxKind.AESTHETIC,
          player, DisplayRig::fallbackViewer);
      if (rig == null) {
        return;
      }
      List<BlockDisplayRef> parts = new ArrayList<>();
      for (int lane = -1; lane <= 1; lane++) {
        BlockDisplayRef part = rig.block(block, ridgePose(lane, 0.001D), null);
        if (part != null) {
          parts.add(part);
        }
      }
      if (parts.isEmpty()) {
        rig.close();
        return;
      }
      rig.reveal();
      for (BlockDisplayRef part : parts) {
        rig.pose(part, ridgePose(parts.indexOf(part) - 1, 0.5D), RIDGE_RISE_TICKS);
      }
      rig.later(RIDGE_RISE_TICKS, () -> {
        for (BlockDisplayRef part : parts) {
          rig.pose(part, ridgePose(parts.indexOf(part) - 1, 0.001D), RIDGE_SINK_TICKS);
        }
      });
      rig.later(RIDGE_RISE_TICKS + RIDGE_SINK_TICKS + 1, rig::close);
    }

    private Transform ridgePose(int lane, double height) {
      Vec3 offset = side.multiply(lane);
      return new Transform(new Vec3(offset.x() - 0.5D, -0.1D, offset.z() - 0.5D), Quat.IDENTITY,
          new Vec3(1D, height, 1D), Quat.IDENTITY);
    }
  }

  private record Rider(LivingRef target, double pickedAt) {
  }

  @ConfigDescription("A slide on natural soft ground with a shovel rolls a ridge of topsoil that carries creatures along.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the ridge runs on past the end of the slide at levels 1, 2 and 3.", impact = "Higher values carry creatures further.")
    double[] extraLengthByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Damage a carried creature takes at levels 1, 2 and 3 before the carry bonus.", impact = "Higher values hit harder.")
    double[] baseDamageByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Damage added for each block a creature was carried.", impact = "Higher values reward longer carries.")
    double carryBonusPerBlock = 0.5D;
    @ConfigDoc(value = "Most damage the carry can add.", impact = "Higher values let long carries hurt more.")
    double carryBonusMax = 4D;
    @ConfigDoc(value = "Ticks of Slowness II a set-down creature gets at levels 1, 2 and 3.", impact = "Higher values hold them longer.")
    long[] slowTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Most creatures one slide can take at levels 1, 2 and 3.", impact = "Higher values gather bigger crowds.")
    int[] targetsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Share of the base damage a player takes.", impact = "Higher values make the ridge hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Horizontal speed a player is pushed with, about 1.5 blocks.", impact = "Higher values shove players further.")
    double playerPush = 0.45D;
    @ConfigDoc(value = "Upward speed a pushed player gets.", impact = "Higher values lift players more.")
    double playerLift = 0.1D;
    @ConfigDoc(value = "Slowest speed the ridge rolls at, in blocks per tick.", impact = "Higher values make short slides reach further.")
    double minSpeed = 0.3D;
    @ConfigDoc(value = "Fastest speed the ridge rolls at, in blocks per tick.", impact = "Higher values let fast slides roll further.")
    double maxSpeed = 0.9D;
    @ConfigDoc(value = "Speed carried creatures are pulled to the crest with, in blocks per tick.", impact = "Higher values keep them tighter to the ridge.")
    double pullSpeed = 0.8D;
    @ConfigDoc(value = "Height of the crest above the ground carried creatures ride at, in blocks.", impact = "Higher values lift them higher.")
    double crestLift = 0.6D;
    @ConfigDoc(value = "Ticks a ridge can roll at most.", impact = "Higher values allow longer slides.")
    int maxTicks = 160;
    @ConfigDoc(value = "Ticks between the ridge's drawn steps.", impact = "Lower values draw a denser ridge at more cost.")
    int cueEvery = 2;
    @ConfigDoc(value = "Shovel durability one slide costs.", impact = "Higher values wear the shovel faster.")
    int shovelCost = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
