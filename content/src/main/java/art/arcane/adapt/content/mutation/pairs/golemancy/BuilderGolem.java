package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.golemancy.GolemNodeWeaving;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Architect, first ability: preview a Mason's Template stamp, then right-click one of your golems
 * with the template and it builds the stamp from its home chest and your Deposit Nodes near the build. More golems
 * clicked with the same template join the job. The job keeps the site loaded while you are online in its world, so it
 * goes on while you are elsewhere; it pauses when you leave and resumes when you come back.
 */
public final class BuilderGolem extends PairAbility<BuilderGolem.Config> {
  private final Map<UUID, Preview> previews = new ConcurrentHashMap<>();
  private final Map<UUID, BuilderJob> jobs = new ConcurrentHashMap<>();
  private final DataKey<String> saved;

  public BuilderGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(Skyhook.ID, GolemNodeWeaving.ID);
    saved = DataKey.of(Id.adapt("mut/" + getId().path() + "/job"), DataCodecs.STRING);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(maxBlocks(level)), 1);
    statLore(v, Format.f(perSecond(level), 0), 2);
    statLore(v, Format.f(helpers(level)), 3);
    statLore(v, Format.f(getConfig().depositRadius, 0), 4);
  }

  @Override
  public void unregister() {
    for (BuilderJob job : List.copyOf(jobs.values())) {
      job.pause();
    }
    jobs.clear();
    previews.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.protectionProbe() || e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_BLOCK
        || e.clickedBlock() == null || e.clickedFace() == null || e.player().isSneaking()) {
      return;
    }
    MasonsTemplate.Data data = template(e.player().inventory().mainHand());
    if (data == null || !UseDebounce.mayUse(e)) {
      return;
    }
    BlockRef anchor = e.clickedBlock().relative(e.clickedFace());
    previews.put(e.player().uuid(), new Preview(anchor.world().uid(), anchor.x(), anchor.y(), anchor.z(),
        data.pattern.fingerprint(), System.currentTimeMillis() + (long) (getConfig().orderSeconds * 1000D)));
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || player.isSneaking()
        || !(e.clicked() instanceof MobRef body)) {
      return;
    }
    MasonsTemplate.Data data = template(player.inventory().mainHand());
    GolemHandle golem = data == null ? null : Golems.of(body).orElse(null);
    int level = getActiveLevel(player);
    if (golem == null || level <= 0 || !player.uuid().equals(golem.owner()) || !UseDebounce.mayUse(e)) {
      return;
    }
    UseDebounce.bound(e);
    if (working(golem.id())) {
      return;
    }
    BuilderJob shared = jobFor(player.uuid(), data.pattern.fingerprint());
    if (shared != null) {
      join(player, shared, golem, level);
      return;
    }
    Preview preview = previews.get(player.uuid());
    BlockRef anchor = preview == null ? null : preview.anchor(player.world(), data.pattern.fingerprint());
    if (anchor == null) {
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.upgrade.architect.master_builder.nothing").resolve(player));
      return;
    }
    fire(player, body, anchor.location(), false, new Order(golem, anchor, data));
  }

  @Override
  public Outcome run(BlockUse use) {
    Order order = context(Order.class);
    PlayerRef player = use.player();
    if (order == null) {
      return Outcome.MISSED;
    }
    List<ArchitectPattern.Placement> placements = order.data().pattern.placements(order.anchor(), order.data().turns,
        order.data().mirror);
    if (BuilderJob.footprint(placements).size() > getConfig().maxFootprintChunks) {
      HudStatus.show(player, TextFormat.YELLOW + Text.key(lang("too_big"))
          .with("chunks", Format.f(getConfig().maxFootprintChunks)).resolve(player));
      return Outcome.MISSED;
    }
    BuilderJob job = new BuilderJob(this, player.uuid(), order.golem(), order.data(), order.anchor(), placements);
    jobs.put(order.golem().id(), job);
    previews.remove(player.uuid());
    job.resume(player);
    save(job);
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    previews.remove(id);
    for (BuilderJob job : List.copyOf(jobs.values())) {
      if (job.owner().equals(id)) {
        job.pause();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    PlayerRef player = e.player();
    for (BuilderJob job : List.copyOf(jobs.values())) {
      if (job.owner().equals(player.uuid())) {
        if (job.world().equals(player.world().uid())) {
          job.resume(player);
        } else {
          job.pause();
        }
      }
    }
  }

  /** Jobs paused by a logout resume; a job saved on a loaded golem before a restart is picked up again. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    for (GolemHandle golem : Golems.all(player.uuid())) {
      if (!jobs.containsKey(golem.id())) {
        restore(player, golem);
      }
    }
    for (BuilderJob job : List.copyOf(jobs.values())) {
      if (job.owner().equals(player.uuid()) && job.world().equals(player.world().uid())) {
        job.resume(player);
      }
    }
  }

  private void join(PlayerRef player, BuilderJob job, GolemHandle golem, int level) {
    if (job.helpers().size() >= helpers(level)) {
      HudStatus.show(player, TextFormat.YELLOW + Text.key(lang("crew_full")).with("count", Format.f(helpers(level)))
          .resolve(player));
      return;
    }
    job.helpers().add(golem);
    save(job);
    HudStatus.show(player, TextFormat.GREEN + Text.key(lang("joined")).with("count", Format.f(job.helpers().size() + 1))
        .resolve(player));
  }

  private boolean working(UUID golem) {
    for (BuilderJob job : jobs.values()) {
      if (job.lead().id().equals(golem) || job.helpers().stream().anyMatch((GolemHandle h) -> h.id().equals(golem))) {
        return true;
      }
    }
    return false;
  }

  private @Nullable BuilderJob jobFor(UUID owner, int fingerprint) {
    for (BuilderJob job : jobs.values()) {
      if (job.owner().equals(owner) && job.template().pattern.fingerprint() == fingerprint) {
        return job;
      }
    }
    return null;
  }

  private void restore(PlayerRef player, GolemHandle golem) {
    Saved record = Json.read(golem.entity().data().get(saved), Saved.class);
    WorldRef world = record == null || record.world == null ? null
        : AdaptApi.platform().host().world(UUID.fromString(record.world));
    if (record == null || world == null || record.template == null || !record.template.hasPattern()) {
      return;
    }
    BlockRef anchor = world.blockAt(record.x, record.y, record.z);
    BuilderJob job = new BuilderJob(this, player.uuid(), golem, record.template, anchor,
        record.template.pattern.placements(anchor, record.template.turns, record.template.mirror));
    job.restore(record.next, record.placed);
    for (GolemHandle helper : Golems.all(player.uuid())) {
      if (record.helpers.contains(helper.id().toString())) {
        job.helpers().add(helper);
      }
    }
    jobs.put(golem.id(), job);
  }

  /** Writes the job's progress on its lead golem, so a restart can pick it up. */
  void save(BuilderJob job) {
    Saved record = new Saved();
    record.template = job.template();
    record.world = job.world().toString();
    record.x = job.anchor().x();
    record.y = job.anchor().y();
    record.z = job.anchor().z();
    record.next = job.next();
    record.placed = job.placed();
    for (GolemHandle helper : job.helpers()) {
      record.helpers.add(helper.id().toString());
    }
    MobRef body = job.lead().entity();
    if (body != null && body.isValid()) {
      AdaptApi.scheduler().runEntity(body, () -> body.data().set(saved, Json.write(record)));
    }
  }

  void ended(BuilderJob job, @Nullable PlayerRef owner) {
    jobs.remove(job.lead().id(), job);
    MobRef body = job.lead().entity();
    if (body != null && body.isValid()) {
      AdaptApi.scheduler().runEntity(body, () -> body.data().remove(saved));
    }
    if (owner == null || !owner.isOnline()) {
      return;
    }
    HudStatus.show(owner, TextFormat.GREEN + Text.key(lang("report")).with("placed", Format.f(job.placed())).resolve(owner)
        + shortfall(owner, "empty", job.stock().empty()) + shortfall(owner, "unreachable", job.stock().unreachable())
        + (job.refused() > 0 ? TextFormat.GRAY + " " + Text.key(lang("refused")).with("count", Format.f(job.refused()))
        .resolve(owner) : ""));
  }

  private String shortfall(PlayerRef owner, String kind, Map<Id, Integer> missing) {
    if (missing.isEmpty()) {
      return "";
    }
    StringJoiner list = new StringJoiner(", ");
    for (Map.Entry<Id, Integer> entry : missing.entrySet()) {
      list.add(entry.getValue() + " " + entry.getKey().path().replace('_', ' '));
    }
    return TextFormat.YELLOW + " " + Text.key(lang(kind)).with("blocks", list.toString()).resolve(owner);
  }

  String lang(String key) {
    return getLocalizationKey() + "." + key;
  }

  int level(PlayerRef owner) {
    return getActiveLevel(owner);
  }

  private static @Nullable MasonsTemplate.Data template(@Nullable ItemRef held) {
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data data = tool == null || held == null ? null : tool.read(held).orElse(null);
    return data != null && data.hasPattern() ? data : null;
  }

  int maxBlocks(int level) {
    return byLevel(getConfig().maxBlocksByLevel, level);
  }

  double perSecond(int level) {
    return Math.max(0.05D, byLevel(getConfig().blocksPerSecondByLevel, level));
  }

  int helpers(int level) {
    return byLevel(getConfig().helpersByLevel, level);
  }

  private record Preview(UUID world, int x, int y, int z, int pattern, long until) {
    @Nullable BlockRef anchor(WorldRef current, int fingerprint) {
      return System.currentTimeMillis() <= until && pattern == fingerprint && current.uid().equals(world)
          ? current.blockAt(x, y, z) : null;
    }
  }

  private record Order(GolemHandle golem, BlockRef anchor, MasonsTemplate.Data data) {
  }

  /** A job's progress as it is saved on the lead golem. */
  static final class Saved {
    MasonsTemplate.Data template;
    String world;
    int x;
    int y;
    int z;
    int next;
    int placed;
    List<String> helpers = new ArrayList<>();
  }

  @ConfigDescription("A golem given a previewed Mason's Template builds it from its home chest and your Deposit Nodes, keeping the site loaded while you are in its world.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks each golem lays per second at levels 1, 2 and 3.", impact = "Higher values build faster.")
    double[] blocksPerSecondByLevel = {8D, 16D, 32D};
    @ConfigDoc(value = "Most blocks one job lays at levels 1, 2 and 3.", impact = "Higher values finish larger stamps.")
    int[] maxBlocksByLevel = {4_096, 8_192, 16_384};
    @ConfigDoc(value = "More golems that can join a job at levels 1, 2 and 3.", impact = "Higher values build with bigger crews.")
    int[] helpersByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around the build within which your Deposit Nodes pay for it.", impact = "Higher values draw on farther storage.")
    double depositRadius = 64D;
    @ConfigDoc(value = "Most chunks a stamp may cover; the job keeps them all loaded.", impact = "Higher values allow wider stamps and load more chunks.")
    int maxFootprintChunks = 16;
    @ConfigDoc(value = "Most blocks one job lays in one tick, across all its golems.", impact = "Higher values let big crews build faster.")
    int maxBlocksPerTick = 4;
    @ConfigDoc(value = "Blocks from a working golem a block it lays may be.", impact = "Higher values let golems build farther from where they stand.")
    double golemReach = 24D;
    @ConfigDoc(value = "Ticks a Deposit Node chunk that did not load at once keeps its short ticket.", impact = "Higher values give slow chunks longer to load.")
    int shortTicketTicks = 40;
    @ConfigDoc(value = "Ticks between redraws of the stamp outline for players without the mod.", impact = "Lower values redraw it more often.")
    int outlineTicks = 40;
    @ConfigDoc(value = "Seconds after a template preview during which a golem can be given that stamp.", impact = "Higher values give more time to reach the golem.")
    double orderSeconds = 60D;
  }
}
