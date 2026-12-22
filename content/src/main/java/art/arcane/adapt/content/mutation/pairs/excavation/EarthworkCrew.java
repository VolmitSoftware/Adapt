package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.GradingStakes;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Golemancy, first ability: right-click one of your bound Breaker or Gatherer golems with Grading
 * Stakes that hold a staked area and it works that plan for you. It cuts soft natural ground above the plane into its
 * home chest and fills holes below the plane from that chest, while you do something else. More golems can take the same
 * stakes up to the level's crew size.
 */
public final class EarthworkCrew extends PairAbility<EarthworkCrew.Config> {
  static final Rgb OUTLINE = SkillMaterial.EXCAVATION_SOIL;
  private final Map<UUID, Crew> crews = new ConcurrentHashMap<>();
  private Subscription kind = Subscription.NONE;

  public EarthworkCrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().crewByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().blocksPerSecondByLevel, level), 0), 2);
    int side = byLevel(getConfig().sideByLevel, level);
    statLore(v, side + " x " + side, 3);
  }

  @Override
  protected void onRuntimeActivated() {
    kind = GolemancyRuntime.jobKind(EarthworkJob.KIND, (String text) -> EarthworkJob.load(this, text));
  }

  @Override
  public void unregister() {
    kind.cancel();
    crews.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef held = e.hand() == Hand.MAIN_HAND ? player.inventory().mainHand() : player.inventory().offHand();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || held == null || held.isEmpty()
        || !GradingStakes.ITEM.read(held).isPresent()) {
      return;
    }
    GolemHandle golem = owned(player, e.clicked());
    if (golem != null && fire(player, e.clicked(), e.clicked().location(), false, new Handoff(golem, held))) {
      e.setCancelled(true);
    }
  }

  private static @Nullable GolemHandle owned(PlayerRef player, EntityRef clicked) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return null;
    }
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef body = handle.entity();
      if (body != null && body.uuid().equals(clicked.uuid())) {
        return handle;
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Handoff handoff = context(Handoff.class);
    PlayerRef owner = use.player();
    if (handoff == null) {
      return Outcome.MISSED;
    }
    GolemHandle golem = handoff.golem();
    if (!golem.state().cores().contains(GolemCoreType.BREAKER) && !golem.state().cores().contains(GolemCoreType.GATHERER)) {
      return refuse(owner, "wrong_core");
    }
    GradingStakes.Grade planned = GradingStakes.planned(owner, handoff.stakes());
    BlockRef corner = GradingStakes.corner(handoff.stakes());
    if (planned == null || corner == null) {
      return refuse(owner, "no_stake");
    }
    if (crewSize(owner) >= byLevel(getConfig().crewByLevel, use.level())) {
      return refuse(owner, "crew_full");
    }
    int side = byLevel(getConfig().sideByLevel, use.level());
    int minX = Math.max(planned.minX(), corner.x() - side / 2);
    int minZ = Math.max(planned.minZ(), corner.z() - side / 2);
    EarthworkJob.Plan plan = new EarthworkJob.Plan(planned.world().uid(), minX, Math.min(planned.maxX(), minX + side - 1), minZ,
        Math.min(planned.maxZ(), minZ + side - 1), planned.height());
    if (plan.maxX() < plan.minX() || plan.maxZ() < plan.minZ() || !GolemancyRuntime.assignJob(golem, new EarthworkJob(this, plan, 0))) {
      return refuse(owner, "busy");
    }
    crews.put(golem.id(), new Crew(owner.uuid(), System.currentTimeMillis()));
    MobRef body = golem.entity();
    body.swingHand(Hand.MAIN_HAND);
    ExcavationFidelity.cue(this, body, "earthwork_crew", FxArgs.builder().flag("assign", true).id("block", corner.type()).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(corner.state()), 8, 0, 1.0D, 0, 0.5D, 0.05D)
            .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.6F, 1.1F));
    return Outcome.QUIET;
  }

  private Outcome refuse(PlayerRef owner, String key) {
    HudStatus.show(owner, TextFormat.RED + text(owner, key));
    return Outcome.MISSED;
  }

  /** Golems of {@code owner} that stepped their plan lately. */
  int crewSize(PlayerRef owner) {
    long now = System.currentTimeMillis();
    int size = 0;
    for (Map.Entry<UUID, Crew> entry : crews.entrySet()) {
      Crew crew = entry.getValue();
      if (now - crew.beat() > getConfig().staleMillis) {
        crews.remove(entry.getKey(), crew);
      } else if (crew.owner().equals(owner.uuid())) {
        size++;
      }
    }
    return size;
  }

  void heartbeat(GolemHandle golem, PlayerRef owner) {
    crews.put(golem.id(), new Crew(owner.uuid(), System.currentTimeMillis()));
  }

  void release(GolemHandle golem) {
    crews.remove(golem.id());
  }

  String text(PlayerRef player, String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player);
  }

  private record Handoff(GolemHandle golem, ItemRef stakes) {
  }

  private record Crew(UUID owner, long beat) {
  }

  @ConfigDescription("Right-click your Breaker or Gatherer golem with staked Grading Stakes and it levels the area into its home chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golems of yours that may work plans at once at levels 1, 2 and 3.", impact = "Higher values put more golems on the dig.")
    int[] crewByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks each golem cuts or fills per second at levels 1, 2 and 3.", impact = "Higher values finish plans sooner.")
    double[] blocksPerSecondByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Side of the largest square a golem works at levels 1, 2 and 3.", impact = "Higher values level bigger sites.")
    int[] sideByLevel = {16, 24, 32};
    @ConfigDoc(value = "Blocks above and below the plane a golem digs or fills.", impact = "Higher values cut taller hills and fill deeper holes.")
    int depth = 8;
    @ConfigDoc(value = "Blocks from the plan's centre you may be while the crew works.", impact = "Higher values let you wander farther before the crew waits.")
    double rangeBlocks = 128D;
    @ConfigDoc(value = "Seconds between golem job steps; keep it at the golem runtime step of 5 ticks.", impact = "Scales the blocks per step from the per second rate.")
    double secondsPerStep = 0.25D;
    @ConfigDoc(value = "Columns of the plan a golem looks at in one step.", impact = "Higher values find work sooner on flat ground and cost more per step.")
    int columnsPerStep = 48;
    @ConfigDoc(value = "Steps between looks while the crew waits on a full or empty chest.", impact = "Higher values wait longer before trying again.")
    int recheckSteps = 8;
    @ConfigDoc(value = "Steps between redraws of the plan outline for you.", impact = "Higher values redraw less often.")
    int outlineSteps = 20;
    @ConfigDoc(value = "Ticks each outline draw lasts.", impact = "Keep it above the steps between draws so the outline does not blink.")
    int outlineTicks = 120;
    @ConfigDoc(value = "Steps between golem dig cues.", impact = "Higher values play fewer arm and soil effects.")
    int cueEverySteps = 2;
    @ConfigDoc(value = "Milliseconds without a step before a golem stops counting toward the crew.", impact = "Higher values keep a stalled golem in the crew longer.")
    long staleMillis = 5000L;
    @ConfigDoc(value = "Blocks a golem fills holes with, tried in order, taken from its home chest.", impact = "Remove one to stop golems using it.")
    String[] fillMaterials = {"dirt", "coarse_dirt", "sand", "gravel"};
  }
}
