package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemSnapshot;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Golemancy, third ability: a golem of yours that dies near you leaves an hourglass where it fell and
 * holds its drops. Use a Time in a Bottle on the hourglass in time and the golem steps back out whole; otherwise the
 * drops fall when the hour runs out. The fallen golem is kept in the owner's data, so a restart loses and doubles nothing.
 */
public final class GolemHourglass extends PairAbility<GolemHourglass.Config> {
  static final Id CUE = Id.adapt("chronos/golem_hourglass");
  static final Id REVIVE_CUE = Id.adapt("chronos/golem_hourglass_revive");
  static final int REVIVE_TICKS = 30;
  private static final DataKey<String> MARKER = DataKey.adapt("chronos_golem_hour", DataCodecs.STRING);
  private static final int MAX_BYTES = 1 << 20;
  private static final long TICK_MILLIS = 50L;
  private static final long RESTORE_DELAY_TICKS = 40L;

  private final MutationStore.PlayerSlot<List<String>> hours =
      MutationStore.player(this, "hours", DataCodecs.STRING_LIST, MAX_BYTES);
  private final Map<UUID, Fall> falling = new ConcurrentHashMap<>();
  private final Map<UUID, Live> live = new ConcurrentHashMap<>();
  private final Map<UUID, Long> revived = new ConcurrentHashMap<>();

  public GolemHourglass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
  }

  /** A golem seen dying: its state before the registry unbinds it, and who it served. */
  private record Fall(GolemSnapshot snapshot, UUID owner, int level, Loc at, double height, double width) {
  }

  /** A standing hourglass: the click box, the cue over it and the owner it belongs to. */
  private record Live(EntityRef marker, UUID owner, FxAttach cue) {
    void end() {
      cue.end();
      if (marker.isValid()) {
        marker.remove();
      }
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowSecondsByLevel, level) * 1000L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().costSecondsByLevel, level), 0) + "s", 2);
  }

  @Override
  public void unregister() {
    for (Live hour : List.copyOf(live.values())) {
      hour.end();
    }
    live.clear();
    falling.clear();
    super.unregister();
  }

  /** Reads the golem before the registry unbinds it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    Optional<GolemHandle> bound = GolemancyRuntime.handle(e.entity());
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (bound.isEmpty() || registry.isEmpty() || bound.get().summoned() || bound.get().body() == GolemBody.BONE
        || !bound.get().isValidated()) {
      return;
    }
    GolemHandle golem = bound.get();
    PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    Loc at = e.entity().location();
    if (level <= 0 || !owner.location().sameWorld(at)
        || owner.location().distanceSquared(at) > getConfig().radius * getConfig().radius
        || revived.getOrDefault(golem.id(), 0L) > AdaptApi.clock().millis()) {
      return;
    }
    falling.put(e.entity().uuid(), new Fall(registry.get().snapshot(golem), owner.uuid(), level, at, e.entity().height(),
        e.entity().width()));
  }

  /** The golem is gone: its drops go into an hourglass, and the roster keeps it for the revival. */
  @Handle(priority = EventPriority.MONITOR)
  public void settle(EntityDeathEvent e) {
    Fall fall = falling.remove(e.entity().uuid());
    PlayerRef owner = fall == null ? null : AdaptApi.platform().host().player(fall.owner());
    if (owner == null) {
      return;
    }
    List<String> stored = new ArrayList<>(hours.getOr(owner, ArrayList::new));
    if (stored.size() >= getConfig().maxHourglasses) {
      return;
    }
    GolemSnapshot lean = fall.snapshot().withoutCargo();
    Optional<GolemRoster.GolemEntry> entry = roster(owner).flatMap((GolemRoster roster) -> roster.golem(fall.snapshot().id()));
    boolean shattered = entry.isPresent() && entry.get().status() == GolemRoster.Status.SHATTERED;
    List<String> drops = new ArrayList<>();
    for (ItemRef drop : e.drops()) {
      drops.add(GolemState.encodeItem(drop));
    }
    long window = byLevel(getConfig().windowSecondsByLevel, fall.level()) * 1000L;
    GolemHour hour = new GolemHour(UUID.randomUUID(), fall.snapshot().id(), fall.at().world().uid(), fall.at().x(),
        fall.at().y(), fall.at().z(), AdaptApi.clock().millis() + window, e.droppedExp(), fall.height(), fall.width(),
        tint(fall.snapshot().body()).packed(), shattered, fall.snapshot().toJson(), drops);
    List<String> before = List.copyOf(stored);
    stored.add(hour.encode());
    if (!hours.set(owner, stored) || !keep(owner, fall.snapshot().body(), fall.at(), lean, entry)) {
      hours.set(owner, before);
      return;
    }
    e.drops().clear();
    e.setDroppedExp(0);
    voidCores(fall.at(), fall.snapshot().id());
    stand(owner, hour);
  }

  /** Puts the golem in the roster as a shattered one holding this ability's state, so only the revival can bring it back. */
  private boolean keep(PlayerRef owner, GolemBody body, Loc at, GolemSnapshot lean, Optional<GolemRoster.GolemEntry> entry) {
    GolemRoster roster = roster(owner).orElse(null);
    if (roster == null) {
      return false;
    }
    UUID id = lean.id();
    if (entry.isEmpty()) {
      roster.add(new GolemRoster.Binding(id, body, lean.primaryCore(), at.world().uid(),
          GolemRoster.chunkKey(at.chunkX(), at.chunkZ()), AdaptApi.clock().millis()));
    } else if (entry.get().status() == GolemRoster.Status.SHATTERED) {
      roster.transition(id, GolemRoster.Status.SHATTERED, GolemRoster.Status.ACTIVE);
    }
    return roster.stow(id, GolemRoster.Status.SHATTERED, lean.toJson());
  }

  /** The Shattered Core the death dropped holds the state the roster no longer matches; it is taken away. */
  private static void voidCores(Loc at, UUID golem) {
    for (EntityRef near : at.world().nearbyEntities(at.position(), 3D, 3D, 3D)) {
      if (near instanceof ItemEntityRef item && GolemItems.packedGolemOf(item.item()).map(PackedGolem::golemId)
          .filter(golem::equals).isPresent()) {
        item.remove();
      }
    }
  }

  private static Optional<GolemRoster> roster(PlayerRef owner) {
    return AdaptApi.players().find(owner.uuid()).map((PlayerProfile profile) ->
        profile.section(GolemRoster.section()));
  }

  private static Rgb tint(GolemBody body) {
    return switch (body) {
      case COPPER -> SkillMaterial.GOLEMANCY_COPPER;
      case IRON -> SkillMaterial.GOLEMANCY_IRON;
      case FROST -> Rgb.of(0xD6F2FF);
      case BONE -> SkillMaterial.GOLEMANCY_RUNE;
    };
  }

  /** The hourglass over the spot: a click box with its cue, ending the hour when the window closes. */
  private void stand(PlayerRef owner, GolemHour hour) {
    WorldRef world = AdaptApi.platform().host().world(hour.world());
    long remaining = hour.expiresAt() - AdaptApi.clock().millis();
    if (world == null || remaining <= 0L) {
      return;
    }
    Loc at = new Loc(world, hour.x(), hour.y(), hour.z());
    long ticks = Math.max(1L, remaining / TICK_MILLIS);
    String tag = owner.uuid() + ":" + hour.id();
    EntityRef marker = world.spawnInteraction(at, getConfig().markerWidth, getConfig().markerHeight, true, (EntityRef entity) -> {
      entity.setPersistent(false);
      entity.setInvulnerable(true);
      entity.data().set(MARKER, tag);
    });
    if (marker == null) {
      return;
    }
    FxArgs args = FxArgs.builder().integer("ticks", (int) Math.min(Integer.MAX_VALUE, ticks)).integer("tint", hour.tint())
        .number("height", hour.height()).number("width", hour.width()).build();
    FxAttach cue = Fx.attach(this, marker, new FxCue(CUE, args), FxKind.AESTHETIC, owner);
    if (!cue.active()) {
      standFallback(owner, at, hour, args, ticks);
    }
    live.put(hour.id(), new Live(marker, owner.uuid(), cue));
    if (!AdaptApi.scheduler().runEntity(marker, () -> expire(owner, hour.id()), ticks, () -> live.remove(hour.id()))) {
      expire(owner, hour.id());
    }
  }

  /** For viewers without attached cues: the hourglass as one timed cue, sand and a bell, and a pack hourglass held for the hour. */
  private void standFallback(PlayerRef owner, Loc at, GolemHour hour, FxArgs args, long ticks) {
    double half = 0.2D * hour.height();
    cue(at.add(0D, 0.5D * hour.height(), 0D), new FxCue(CUE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner,
        (FxEmitter cueFx) -> cueFx
        .particle(ChronosCues.fallingSand(), 6, 0D, half, 0D, 0.15D, 0D)
        .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), 4, 0D, half, 0D, 0.2D, 0D)
        .sound(Sounds.BLOCK_BELL_RESONATE, 0.5F, 0.8F));
    ChronosCues.packCard(this, at.add(0D, 0.5D * hour.height() + half, 0D), owner, PackLook.HOUR_RIBS, null, 2D * half,
        Quat.IDENTITY, (int) Math.min(Integer.MAX_VALUE - 12, ticks));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    String tag = e.clicked().data().get(MARKER);
    if (tag == null) {
      return;
    }
    PlayerRef player = e.player();
    int split = tag.indexOf(':');
    if (split < 0 || !player.uuid().toString().equals(tag.substring(0, split)) || getActiveLevel(player) <= 0) {
      return;
    }
    e.setCancelled(true);
    UUID id = UUID.fromString(tag.substring(split + 1));
    GolemHour hour = find(player, id);
    if (hour == null) {
      end(id);
      return;
    }
    if (hour.expiresAt() <= AdaptApi.clock().millis()) {
      expire(player, id);
      return;
    }
    int level = getActiveLevel(player);
    double cost = byLevel(getConfig().costSecondsByLevel, level);
    Hand pay = payer(player, cost);
    if (pay == null) {
      if (e.hand() == Hand.MAIN_HAND) {
        HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".no_time")
            .with("seconds", Format.f(cost, 0)).resolve(player));
      }
      return;
    }
    revive(player, hour, level, cost, pay);
  }

  private static @Nullable Hand payer(PlayerRef player, double cost) {
    for (Hand hand : new Hand[] {Hand.MAIN_HAND, Hand.OFF_HAND}) {
      if (AuraKit.stored(player, hand) + 1.0E-6D >= cost) {
        return hand;
      }
    }
    return null;
  }

  private void revive(PlayerRef player, GolemHour hour, int level, double cost, Hand pay) {
    GolemSnapshot full = GolemSnapshot.fromJson(hour.snapshot()).orElse(null);
    WorldRef world = AdaptApi.platform().host().world(hour.world());
    GolemRoster roster = roster(player).orElse(null);
    GolemSnapshot lean = full == null ? null : full.withoutCargo();
    boolean held = lean != null && roster != null && roster.golem(lean.id())
        .filter((GolemRoster.GolemEntry entry) -> entry.status() == GolemRoster.Status.SHATTERED && entry.holds(lean.toJson()))
        .isPresent();
    if (!held || world == null) {
      expire(player, hour.id());
      return;
    }
    Loc at = new Loc(world, hour.x(), hour.y(), hour.z());
    GolemMending mending = owned(GolemMending.ID, GolemMending.class);
    MobRef golem = mending == null || !canInteract(player, at) ? null : mending.revive(player, lean, at);
    if (golem == null) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".blocked").resolve(player));
      return;
    }
    AuraKit.spend(player, pay, cost);
    remove(player, hour.id());
    end(hour.id());
    long cooldown = byLevel(getConfig().perGolemCooldownMinutesByLevel, level) * 60_000L;
    revived.put(hour.golem(), AdaptApi.clock().millis() + cooldown);
    HudStatus.cooldown(player, this, cooldown);
    refill(player, golem, full);
    reviveFx(golem, player, hour);
  }

  /** What the golem carried, held and wore comes back with it; a worn piece it cannot take falls at its feet. */
  private void refill(PlayerRef owner, MobRef golem, GolemSnapshot full) {
    GolemHandle handle = GolemancyRuntime.handle(golem).orElse(null);
    if (handle == null) {
      return;
    }
    handle.setCarriedEncoded(full.carried());
    if (full.held() != null) {
      handle.setHeldEncoded(full.held());
    }
    for (Map.Entry<GolemEquipmentSlot, String> worn : full.equipment().entrySet()) {
      try {
        ItemRef item = GolemState.decodeItem(worn.getValue());
        if (!handle.equip(worn.getKey(), item)) {
          golem.world().dropItemNaturally(golem.location().position(), item);
        }
      } catch (IllegalArgumentException unreadable) {
        AdaptApi.log().error("Golem Hourglass could not read an item worn by golem " + full.id() + ".", unreadable);
      }
    }
  }

  private void reviveFx(MobRef golem, PlayerRef owner, GolemHour hour) {
    cue(golem, new FxCue(REVIVE_CUE, FxArgs.builder().integer("ticks", REVIVE_TICKS).integer("tint", hour.tint())
        .number("height", golem.height()).number("width", golem.width()).build()), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL,
        owner, (FxEmitter cueFx) -> cueFx
        .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.8F), 12, 0D, 0.2D * golem.height(), 0D, 0.4D, 0.02D)
        .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.8F, 1F)
        .sound(Sounds.BLOCK_BELL_USE, 0.6F, 1F));
  }

  /** The hour ran out: its drops fall where the golem died, and a golem that left no core is gone for good. */
  private void expire(PlayerRef owner, UUID id) {
    GolemHour hour = find(owner, id);
    end(id);
    WorldRef world = hour == null ? null : AdaptApi.platform().host().world(hour.world());
    if (hour == null || world == null) {
      return;
    }
    remove(owner, id);
    Loc at = new Loc(world, hour.x(), hour.y(), hour.z());
    for (String stored : hour.drops()) {
      try {
        world.dropItemNaturally(at.position(), GolemState.decodeItem(stored));
      } catch (IllegalArgumentException unreadable) {
        AdaptApi.log().error("Golem Hourglass could not read a held item of golem " + hour.golem() + ".", unreadable);
      }
    }
    if (hour.experience() > 0) {
      world.spawnExperience(at.position(), hour.experience());
    }
    GolemSnapshot full = GolemSnapshot.fromJson(hour.snapshot()).orElse(null);
    GolemRoster roster = roster(owner).orElse(null);
    if (full == null || roster == null) {
      return;
    }
    if (hour.shattered()) {
      world.dropItemNaturally(at.position(), GolemItems.shatteredCore(
          new PackedGolem(full.id(), owner.uuid(), full.withoutCargo().toJson()), full.body()));
    } else {
      roster.remove(full.id(), GolemRoster.Status.SHATTERED);
    }
  }

  private @Nullable GolemHour find(PlayerRef owner, UUID id) {
    for (String line : hours.getOr(owner, ArrayList::new)) {
      GolemHour hour = GolemHour.decode(line);
      if (hour != null && hour.id().equals(id)) {
        return hour;
      }
    }
    return null;
  }

  private void remove(PlayerRef owner, UUID id) {
    List<String> kept = new ArrayList<>();
    for (String line : hours.getOr(owner, ArrayList::new)) {
      GolemHour hour = GolemHour.decode(line);
      if (hour != null && !hour.id().equals(id)) {
        kept.add(line);
      }
    }
    hours.set(owner, kept.isEmpty() ? null : kept);
  }

  private void end(UUID id) {
    Live hour = live.remove(id);
    if (hour != null) {
      hour.end();
    }
  }

  /** Hourglasses that outlived a restart or a logout stand again, or give up their drops if their hour is over. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    AdaptApi.scheduler().runEntity(player, () -> {
      if (getActiveLevel(player) <= 0) {
        return;
      }
      for (String line : List.copyOf(hours.getOr(player, ArrayList::new))) {
        GolemHour hour = GolemHour.decode(line);
        if (hour == null) {
          continue;
        }
        if (hour.expiresAt() <= AdaptApi.clock().millis()) {
          expire(player, hour.id());
        } else if (!live.containsKey(hour.id())) {
          stand(player, hour);
        }
      }
    }, RESTORE_DELAY_TICKS);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    for (Map.Entry<UUID, Live> entry : List.copyOf(live.entrySet())) {
      if (entry.getValue().owner().equals(owner)) {
        end(entry.getKey());
      }
    }
  }

  /** Splitting the mutation wipes this ability's data, so the held items fall first. */
  @Handle(priority = EventPriority.LOW)
  public void on(SkillUnmutateEvent e) {
    if (!e.pair().equals(getSlot().pair())) {
      return;
    }
    PlayerRef player = e.player();
    for (String line : List.copyOf(hours.getOr(player, ArrayList::new))) {
      GolemHour hour = GolemHour.decode(line);
      if (hour != null) {
        expire(player, hour.id());
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("A golem of yours that dies near you leaves an hourglass; use a Time in a Bottle on it in time and the golem returns whole.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the hourglass stands at levels 1, 2 and 3, in seconds.", impact = "Higher values leave more time to reach it.")
    int[] windowSecondsByLevel = {60, 90, 120};
    @ConfigDoc(value = "Stored bottle seconds one revival costs at levels 1, 2 and 3.", impact = "Higher values drain bottles faster.")
    double[] costSecondsByLevel = {120D, 90D, 60D};
    @ConfigDoc(value = "Minutes before the same golem can leave an hourglass again after a revival, at levels 1, 2 and 3.", impact = "Higher values make each golem's return rarer.")
    int[] perGolemCooldownMinutesByLevel = {5, 4, 3};
    @ConfigDoc(value = "How close to you the golem must die, in blocks.", impact = "Higher values keep golems farther away revivable.")
    double radius = 48D;
    @ConfigDoc(value = "Most hourglasses one player can have standing at once.", impact = "Higher values keep more fallen golems at once and store more data.")
    int maxHourglasses = 8;
    @ConfigDoc(value = "Width of the click box of an hourglass, in blocks.", impact = "Higher values make the hourglass easier to hit.")
    float markerWidth = 0.9F;
    @ConfigDoc(value = "Height of the click box of an hourglass, in blocks.", impact = "Higher values make the hourglass easier to hit.")
    float markerHeight = 1.6F;
  }
}
