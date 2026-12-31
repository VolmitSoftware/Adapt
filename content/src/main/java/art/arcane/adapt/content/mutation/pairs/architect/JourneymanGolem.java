package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.golemancy.InputNodeBehavior;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.node.NodeContainers;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Golemancy, second ability: right-click one of your golems with a Chalk Wand holding a finished
 * guide, or a Mason's Template you set down somewhere, and the golem builds it block by block from its linked chest,
 * then its own cargo, while you stay within range. Every block is a real placement paid with a real item.
 */
public final class JourneymanGolem extends PairAbility<JourneymanGolem.Config> {
  private final Map<UUID, JourneymanJob> jobs = new ConcurrentHashMap<>();
  private final Map<UUID, Preview> previews = new ConcurrentHashMap<>();
  private final DataKey<String> saved;

  public JourneymanGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    saved = DataKey.of(Id.adapt("mut/" + getId().path() + "/job"), DataCodecs.STRING);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(perSecond(level), 0), 1);
    statLore(v, Format.f(maxJob(level)), 2);
    statLore(v, Format.f(builders(level)), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (JourneymanJob job : List.copyOf(jobs.values())) {
      job.pause();
    }
    jobs.clear();
    previews.clear();
    super.unregister();
  }

  double perSecond(int level) {
    return Math.max(0.05D, byLevel(getConfig().blocksPerSecondByLevel, level));
  }

  int maxJob(int level) {
    return byLevel(getConfig().maxJobByLevel, level);
  }

  int builders(int level) {
    return byLevel(getConfig().buildersByLevel, level);
  }

  String lang(String key) {
    return getLocalizationKey() + "." + key;
  }

  boolean allowsChest(PlayerRef player, BlockRef chest) {
    return allows(ProtectionCheck.ACCESS_CHEST, player, chest.center(), null);
  }

  /** Where the last template click set the stamp down, kept for {@code previewSeconds}. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.protectionProbe() || e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_BLOCK
        || e.clickedBlock() == null || e.clickedFace() == null || e.player().isSneaking() || getActiveLevel(e.player()) <= 0) {
      return;
    }
    MasonsTemplate.Data data = template(e.player().inventory().mainHand());
    if (data == null) {
      return;
    }
    BlockRef anchor = e.clickedBlock().relative(e.clickedFace());
    previews.put(e.player().uuid(), new Preview(anchor.world().uid(), anchor.x(), anchor.y(), anchor.z(), data.pattern.fingerprint(),
        System.currentTimeMillis() + (long) (getConfig().previewSeconds * 1000D)));
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.protectionProbe() || level <= 0 || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || player.isSneaking()
        || !(e.clicked() instanceof MobRef body)) {
      return;
    }
    Optional<GolemHandle> found = GolemancyRuntime.handle(body);
    ItemRef held = player.inventory().mainHand();
    if (found.isEmpty() || !found.get().owner().equals(player.uuid()) || held == null || held.isEmpty()) {
      return;
    }
    GolemHandle golem = found.get();
    JourneymanPlan plan = plan(player, golem, held);
    if (plan == null || !UseDebounce.mayUse(e)) {
      return;
    }
    UseDebounce.bound(e);
    if (jobs.containsKey(golem.id())) {
      return;
    }
    if (plan.size() > maxJob(level)) {
      HudStatus.show(player, Text.key(lang("too_big")).with("count", Format.f(maxJob(level))).resolve(player));
      return;
    }
    if (!supplied(golem)) {
      HudStatus.show(player, Text.key(lang("no_supply")).resolve(player));
      return;
    }
    if (working(player.uuid()) >= builders(level)) {
      HudStatus.show(player, Text.key(lang("crew_full")).with("count", Format.f(builders(level))).resolve(player));
      return;
    }
    fire(player, body, body.location(), false, new Order(golem, plan));
  }

  @Override
  public Outcome run(BlockUse use) {
    Order order = context(Order.class);
    if (order == null) {
      return Outcome.MISSED;
    }
    JourneymanJob job = new JourneymanJob(this, use.player().uuid(), order.golem(), order.plan());
    jobs.put(order.golem().id(), job);
    previews.remove(use.player().uuid());
    save(job);
    job.resume();
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    previews.remove(e.player().uuid());
    for (JourneymanJob job : List.copyOf(jobs.values())) {
      if (job.owner().equals(e.player().uuid())) {
        job.pause();
        jobs.remove(job.golem().id(), job);
      }
    }
  }

  /** A job saved on a golem before a restart or a logout picks up again when its owner is back. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (getActiveLevel(player) <= 0 || registry.isEmpty()) {
      return;
    }
    for (GolemHandle golem : registry.get().loadedOf(player.uuid())) {
      MobRef body = golem.entity();
      if (body == null || jobs.containsKey(golem.id())) {
        continue;
      }
      JourneymanPlan.Saved record = body.data().has(saved) ? Json.read(body.data().get(saved), JourneymanPlan.Saved.class) : null;
      ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
      JourneymanPlan plan = record == null || record.recipe == null ? null
          : JourneymanPlan.restore(record.recipe, chalk == null ? 0D : chalk.arcRadiusLimit());
      if (plan == null) {
        continue;
      }
      JourneymanJob job = new JourneymanJob(this, player.uuid(), golem, plan);
      job.restore(record.next, record.placed);
      jobs.put(golem.id(), job);
      job.resume();
    }
  }

  void save(JourneymanJob job) {
    JourneymanPlan.Saved record = new JourneymanPlan.Saved();
    record.recipe = job.plan().recipe();
    record.next = job.next();
    record.placed = job.placed();
    MobRef body = job.golem().entity();
    if (body != null && body.isValid()) {
      AdaptApi.scheduler().runEntity(body, () -> body.data().set(saved, Json.write(record)));
    }
  }

  void ended(JourneymanJob job) {
    jobs.remove(job.golem().id(), job);
    MobRef body = job.golem().entity();
    if (body != null && body.isValid()) {
      AdaptApi.scheduler().runEntity(body, () -> body.data().remove(saved));
    }
  }

  private int working(UUID owner) {
    int count = 0;
    for (JourneymanJob job : jobs.values()) {
      count += job.owner().equals(owner) ? 1 : 0;
    }
    return count;
  }

  /** The plan the held item gives: a chalk guide filled with a block, or the template where it was last set down. */
  private @Nullable JourneymanPlan plan(PlayerRef player, GolemHandle golem, ItemRef held) {
    MasonsTemplate.Data data = template(held);
    if (data != null) {
      Skyhook skyhook = ArchitectBuilds.find(Skyhook.ID, Skyhook.class);
      Preview preview = previews.get(player.uuid());
      BlockRef anchor = preview == null ? null : preview.anchor(player.world(), data.pattern.fingerprint());
      if (skyhook == null || skyhook.getActiveLevel(player) <= 0) {
        return null;
      }
      if (anchor == null) {
        HudStatus.show(player, Text.key("adapt.upgrade.architect.master_builder.nothing").resolve(player));
        return null;
      }
      return JourneymanPlan.template(data, anchor);
    }
    ChalkWandItem.WandData wand = ChalkWandItem.read(held);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    MasterBuilder builder = ArchitectBuilds.find(MasterBuilder.ID, MasterBuilder.class);
    if (wand == null || wand.plan().isEmpty() || chalk == null || builder == null || builder.getActiveLevel(player) <= 0
        || chalk.getActiveLevel(player) < wand.mode().requiredLevel() || chalk.guide(player, wand).isEmpty()) {
      return null;
    }
    Id block = fillBlock(player, golem);
    if (block == null) {
      HudStatus.show(player, Text.key(lang("no_block")).resolve(player));
      return null;
    }
    return JourneymanPlan.chalk(wand, builder.preference(player, MasterBuilder.SHAPE), getConfig().chalkHeight, chalk.arcRadiusLimit(),
        block, player.world());
  }

  /** The block a chalk fill is made of: your off hand or hotbar first, then the first building block in the golem's chest. */
  private @Nullable Id fillBlock(PlayerRef player, GolemHandle golem) {
    BlockStateRef held = ArchitectBuilds.placedState(player.inventory().offHand());
    for (int slot = 0; held == null && slot < 9; slot++) {
      held = ArchitectBuilds.placedState(player.inventory().item(slot));
    }
    if (held != null) {
      return held.type();
    }
    BlockRef chest = InputNodeBehavior.linkedChest(golem);
    Optional<InventoryRef> inventory = chest == null ? Optional.empty() : NodeContainers.inventory(chest);
    for (int slot = 0; inventory.isPresent() && slot < inventory.get().size(); slot++) {
      BlockStateRef state = ArchitectBuilds.placedState(inventory.get().item(slot));
      if (state != null) {
        return state.type();
      }
    }
    return null;
  }

  private static boolean supplied(GolemHandle golem) {
    return InputNodeBehavior.linkedChest(golem) != null || !golem.state().carried().isEmpty();
  }

  private static @Nullable MasonsTemplate.Data template(@Nullable ItemRef held) {
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data data = tool == null || held == null ? null : tool.read(held).orElse(null);
    return data != null && data.hasPattern() ? data : null;
  }

  private record Order(GolemHandle golem, JourneymanPlan plan) {
  }

  private record Preview(UUID world, int x, int y, int z, int pattern, long until) {
    @Nullable BlockRef anchor(art.arcane.adapt.platform.world.WorldRef current, int fingerprint) {
      return System.currentTimeMillis() <= until && pattern == fingerprint && current.uid().equals(world)
          ? current.blockAt(x, y, z) : null;
    }
  }

  @ConfigDescription("Give a golem a chalk guide or a Mason's Template and it builds it from its chest while you are nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one golem lays per second at levels 1, 2 and 3.", impact = "Higher values build faster.")
    double[] blocksPerSecondByLevel = {2D, 4D, 8D};
    @ConfigDoc(value = "Most blocks one job lays at levels 1, 2 and 3.", impact = "Higher values take bigger jobs.")
    int[] maxJobByLevel = {512, 2_048, 8_192};
    @ConfigDoc(value = "Golems that can build at once at levels 1, 2 and 3.", impact = "Higher values build several jobs at once.")
    int[] buildersByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from its golem you may be before the job waits for you.", impact = "Higher values let you wander farther.")
    double ownerRange = 64D;
    @ConfigDoc(value = "Blocks a cell may be from the golem when it is laid.", impact = "Higher values let golems build from farther away.")
    double cellReach = 5D;
    @ConfigDoc(value = "Most blocks one golem lays in one tick.", impact = "Higher values let a catch-up burst lay more at once.")
    int buildBlocksPerTick = 4;
    @ConfigDoc(value = "Ticks between a walking golem's path requests.", impact = "Lower values repath more often.")
    int repathTicks = 10;
    @ConfigDoc(value = "Blocks laid between saves of a job's progress.", impact = "Lower values lose less work to a crash.")
    int saveEvery = 32;
    @ConfigDoc(value = "Layers a chalk wall guide stacks when a golem fills it.", impact = "Higher values build taller walls.")
    int chalkHeight = 3;
    @ConfigDoc(value = "Seconds after a template click during which a golem can be given that stamp.", impact = "Higher values give more time to reach the golem.")
    double previewSeconds = 60D;
  }
}
