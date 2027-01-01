package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Axes leading Excavation, third ability: right-clicking the top of soft ground with an axe splits the earth in a line
 * along your look. The fissure runs on at speed, launching, damaging and shredding every creature on it. Nothing is
 * dug: the heave is only drawn.
 */
public final class RivenEarth extends PairAbility<RivenEarth.Config> {
  private final Map<UUID, Job> jobs = playerState();

  public RivenEarth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
    requires(SunderingCleave.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lengthByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    for (Job job : List.copyOf(jobs.values())) {
      stop(job);
    }
    jobs.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || e.clickedFace() != BlockFace.UP || !ItemKinds.isAxe(player.inventory().mainHand())
        || AxeFelling.isWood(clicked.type()) || !ExcavationBlocks.isShovelable(clicked.type())
        || getActiveLevel(player) <= 0 || jobs.containsKey(player.uuid())) {
      return;
    }
    fire(player, null, clicked.location(), false, clicked);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef clicked = context(BlockRef.class);
    PlayerRef player = use.player();
    if (clicked == null) {
      return Outcome.MISSED;
    }
    Vec3 look = player.eyeLocation().direction();
    double flat = Math.hypot(look.x(), look.z());
    if (flat < getConfig().minLook) {
      return Outcome.MISSED;
    }
    Vec3 heading = new Vec3(look.x() / flat, 0D, look.z() / flat);
    List<Vec3> line = line(clicked, heading, byLevel(getConfig().lengthByLevel, use.level()));
    if (line.size() < 2) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    Job job = new Job(player, line, byLevel(config.damageByLevel, use.level()));
    jobs.put(player.uuid(), job);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    int ticks = (int) Math.ceil(line.size() / Math.max(0.1D, config.blocksPerTick)) + 1;
    BlockRef ground = clicked;
    cue(clicked.center(), new FxCue(AxesDeclarations.CUE_RIVEN_EARTH, FxArgs.builder().vector("direction", heading)
        .integer("length", line.size() - 1).integer("ticks", ticks + config.settleTicks).id("block", clicked.type()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> {
          Vec3 end = line.get(line.size() - 1);
          plain.line(Particles.blockCrack(ground.state()), end.x(), end.y(), end.z(), Math.min(24, line.size() * 2))
              .sound(Sounds.BLOCK_GRAVEL_BREAK, 1F, 0.7F);
        });
    job.task = AdaptApi.scheduler().repeatEntity(player, () -> step(job), 1L, 1L, () -> stop(job));
    if (job.task == null) {
      jobs.remove(player.uuid(), job);
      return Outcome.MISSED;
    }
    return Outcome.QUIET;
  }

  /** The ground points the fissure passes, one block apart: it follows a step up or down and ends at the first block that is not soft. */
  private List<Vec3> line(BlockRef clicked, Vec3 heading, int length) {
    WorldRef world = clicked.world();
    List<Vec3> points = new ArrayList<>(length + 1);
    int surface = clicked.y();
    points.add(new Vec3(clicked.x() + 0.5D, surface + 1D, clicked.z() + 0.5D));
    for (int step = 1; step <= length; step++) {
      int x = (int) Math.floor(clicked.x() + 0.5D + heading.x() * step);
      int z = (int) Math.floor(clicked.z() + 0.5D + heading.z() * step);
      Integer next = surface(world, x, z, surface);
      if (next == null) {
        break;
      }
      surface = next;
      points.add(new Vec3(clicked.x() + 0.5D + heading.x() * step, surface + 1D, clicked.z() + 0.5D + heading.z() * step));
    }
    return points;
  }

  private @Nullable Integer surface(WorldRef world, int x, int z, int from) {
    for (int rise : new int[]{0, 1, -1}) {
      BlockRef ground = world.blockAt(x, from + rise, z);
      BlockRef above = world.blockAt(x, from + rise + 1, z);
      if (ExcavationBlocks.isShovelable(ground.type()) && (above.isAir() || above.isPassable())) {
        return from + rise;
      }
    }
    return null;
  }

  private void step(Job job) {
    PlayerRef player = job.player;
    if (!player.isOnline()) {
      stop(job);
      return;
    }
    int from = job.reached;
    int to = Math.min(job.line.size() - 1, (int) Math.floor((job.age + 1) * getConfig().blocksPerTick));
    job.age++;
    for (int index = from; index <= to; index++) {
      strike(job, job.line.get(index));
    }
    job.reached = to + 1;
    if (to >= job.line.size() - 1) {
      stop(job);
    }
  }

  private void strike(Job job, Vec3 point) {
    PlayerRef player = job.player;
    Config config = getConfig();
    WorldRef world = player.world();
    double reach = config.hitRadius;
    for (EntityRef nearby : world.entitiesIn(Box.around(point.add(0D, config.hitHeight / 2D - 1D, 0D), reach, config.hitHeight / 2D + 1D, reach),
        (EntityRef entity) -> entity instanceof LivingRef)) {
      LivingRef target = (LivingRef) nearby;
      Loc at = target.location();
      double dx = at.x() - point.x();
      double dz = at.z() - point.z();
      if (target.uuid().equals(player.uuid()) || dx * dx + dz * dz > reach * reach || at.y() < point.y() - 1D
          || at.y() > point.y() + config.hitHeight || job.struck.contains(target.uuid()) || target.isDead() || !target.isValid()
          || !(target instanceof PlayerRef || !TargetRules.claimed(target)) || !TargetRules.harmable(this, player, target)) {
        continue;
      }
      job.struck.add(target.uuid());
      boolean launch = !TargetRules.isBoss(target);
      AdaptApi.scheduler().runEntity(target, () -> {
        AbilityDamage.deal(target, job.damage, player);
        AxesKit.addSunder(player, target, config.sunderStacks);
        if (launch) {
          target.setVelocity(new Vec3(0D, HangingMoment.launchSpeed(config.launchBlocks), 0D));
        }
      });
    }
  }

  private void stop(Job job) {
    jobs.remove(job.player.uuid(), job);
    if (job.task != null) {
      job.task.cancel();
    }
  }

  private static final class Job {
    private final PlayerRef player;
    private final List<Vec3> line;
    private final double damage;
    private final Set<UUID> struck = new HashSet<>();
    private int reached;
    private int age;
    private volatile @Nullable TaskHandle task;

    private Job(PlayerRef player, List<Vec3> line, double damage) {
      this.player = player;
      this.line = line;
      this.damage = damage;
    }
  }

  @ConfigDescription("Right-click soft ground with an axe to split the earth in a line, launching and shredding everything on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fissure length in blocks at levels 1, 2 and 3.", impact = "Higher values reach farther.")
    int[] lengthByLevel = {10, 14, 18};
    @ConfigDoc(value = "Damage to each creature on the line at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Blocks the fissure runs each tick; 1.5 is 30 blocks a second.", impact = "Higher values run it faster.")
    double blocksPerTick = 1.5D;
    @ConfigDoc(value = "Blocks either side of the line in which a creature is struck.", impact = "Higher values widen the line.")
    double hitRadius = 1.5D;
    @ConfigDoc(value = "Blocks above the ground in which a creature is struck.", impact = "Higher values catch creatures in the air.")
    double hitHeight = 2.5D;
    @ConfigDoc(value = "Blocks a struck creature is thrown up.", impact = "Higher values throw it higher.")
    double launchBlocks = 1.5D;
    @ConfigDoc(value = "Sunder stacks each struck creature takes.", impact = "Higher values shred armor faster.")
    int sunderStacks = 1;
    @ConfigDoc(value = "Smallest horizontal look that gives a direction.", impact = "Higher values refuse near-vertical looks.")
    double minLook = 0.1D;
    @ConfigDoc(value = "Ticks the drawn fissure holds after it ends.", impact = "Higher values leave the crack on screen longer.")
    int settleTicks = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
