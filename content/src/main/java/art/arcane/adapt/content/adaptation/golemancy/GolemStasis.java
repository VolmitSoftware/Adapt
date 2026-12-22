/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemFit;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemPacking;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemTeleport;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemSnapshot;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.DormantGolemPlacement;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.content.skill.golemancy.CopperCare;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class GolemStasis extends SimpleAdaptation<GolemStasis.Config> {
  public static final Id ID = Id.adapt("golem/stasis");
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final long MILLIS_PER_SECOND = 1_000L;
  private static final int TICKS_PER_SECOND = 20;
  private static final int MAX_RECALL_COOLDOWN_SECONDS = 60;
  private static final long PRESENT_MILLIS = 10_000L;
  private static final int DELIVER_GUARD_TICKS = 60;

  private final Map<UUID, PackChannel> channelsByGolem = new ConcurrentHashMap<>();
  private final Map<UUID, PackChannel> channelsByOwner = new ConcurrentHashMap<>();
  private final RecallCooldowns recalls = new RecallCooldowns();
  private volatile GolemPacking.Packer packer;

  public GolemStasis() {
    super(ID);
    needs(PlatformNeed.partialAttribute(Attributes.SCALE, "golems keep their vanilla size"));
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.golemancy.stasis");
    setIcon(Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void unregister() {
    GolemPacking.Packer registered = packer;
    packer = null;
    if (registered != null) {
      GolemPacking.unregister(registered);
    }
    GolemTeleport.show(null);
    for (PackChannel channel : List.copyOf(channelsByGolem.values())) {
      onGolemThread(channel, () -> abort(channel, false));
    }
    recalls.clear();
    super.unregister();
  }

  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    int channelTicks = StasisRules.channelTicks(config.channelSecondsByLevel, level);
    if (channelTicks > 0) {
      statLore(v, TextFormat.YELLOW, "* ", (double) channelTicks / TICKS_PER_SECOND, 1);
    } else {
      unlockLore(v, Text.key("adapt.golemancy.stasis.lore2"));
    }
    unlockLore(v, Text.key("adapt.golemancy.stasis.lore3"));
    if (GolemancyRules.unlocked(level, config.packedHealLevel)) {
      statLore(v, config.packedHealAmount, 4);
      statLore(v, TextFormat.YELLOW, "* ", config.packedHealIntervalSeconds, 5);
    }
    if (GolemancyRules.unlocked(level, config.recallLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.stasis.lore6"));
      statLore(v, TextFormat.YELLOW, "* ", config.recallCooldownSeconds, 7);
    }
  }


  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PackChannel channel = channelsByGolem.get(e.entity().uuid());
    if (channel != null) {
      abort(channel, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PackChannel channel = channelsByOwner.get(e.player().uuid());
    if (channel != null) {
      onGolemThread(channel, () -> abort(channel, false));
    }
  }

  @Override
  protected void onRuntimeActivated() {
    GolemPacking.Packer next = new Packer();
    packer = next;
    GolemPacking.register(next);
    GolemTeleport.show(new TeleportRite(this));
  }

  @Override
  protected List<?> createCompanionListeners() {
    return List.of(new DormantGolemPlacement(this::awaken));
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.channelSecondsByLevel = StasisRules.clampChannelSeconds(loadedConfig.channelSecondsByLevel);
    loadedConfig.channelAbortDistance = GolemancyRules.nonNegative(loadedConfig.channelAbortDistance);
    loadedConfig.packedHealAmount = GolemancyRules.nonNegative(loadedConfig.packedHealAmount);
    loadedConfig.packedHealIntervalSeconds = Math.max(1, loadedConfig.packedHealIntervalSeconds);
    loadedConfig.recallCooldownSeconds = Math.clamp(loadedConfig.recallCooldownSeconds, 0, MAX_RECALL_COOLDOWN_SECONDS);
  }

  boolean packs(PlayerRef player) {
    return getActiveLevel(player) >= 1;
  }

  boolean recalls(PlayerRef player) {
    return GolemancyRules.unlocked(getActiveLevel(player), getConfig().recallLevel);
  }

  void pack(PlayerRef player, GolemHandle handle) {
    int level = getActiveLevel(player);
    if (level < 1 || handle.summoned() || !player.uuid().equals(handle.owner()) || GolemancyRuntime.excluded(handle.entity())) {
      return;
    }
    if (busy(player.uuid(), handle.entity().uuid(), System.currentTimeMillis())) {
      warn(player, Text.key("adapt.golemancy.stasis.busy"));
      return;
    }
    Mutations.landed(this, player);
    int ticks = StasisRules.channelTicks(getConfig().channelSecondsByLevel, level);
    if (ticks > 0) {
      channel(player, handle, ticks);
      return;
    }
    packOnGolemThread(player, handle, PackRite.Ending.CARRY, () -> {
    });
  }

  /**
   * Packs the player's golem into its Dormant Golem item at once, with no channel and no cooldown; the body is removed only
   * after its state is saved. False when the golem is not the player's, is busy or cannot be packed now.
   */
  public boolean packNow(PlayerRef player, GolemHandle handle) {
    if (handle.isRetired() || handle.summoned() || !player.uuid().equals(handle.owner()) || GolemancyRuntime.excluded(handle.entity())
        || GolemancyRuntime.registry().isEmpty() || busy(player.uuid(), handle.entity().uuid(), System.currentTimeMillis())) {
      return false;
    }
    packOnGolemThread(player, handle, PackRite.Ending.CARRY, () -> {
    });
    return true;
  }

  /**
   * Awakens the Dormant Golem {@code dormant} in the cell at {@code at} after the usual checks (open cell, caps, build
   * permission). The item must be in one of the player's hands; on READY one is taken, on any refusal it stays.
   */
  public AwakenVerdict awakenAt(PlayerRef player, ItemRef dormant, Loc at) {
    PackedGolem item = GolemItems.packedGolemOf(dormant).orElse(null);
    GolemSnapshot snapshot = item == null ? null : GolemSnapshot.fromJson(item.state())
        .filter(read -> read.id().equals(item.golemId()) && read.owner().equals(item.owner()))
        .orElse(null);
    Loc cell = new Loc(at.world(), at.blockX() + 0.5D, at.blockY(), at.blockZ() + 0.5D).withRotation(player.location().yaw() + 180F, 0F);
    Hand hand = handHolding(player.inventory(), item);
    if (item != null && hand == null) {
      return AwakenVerdict.UNAVAILABLE;
    }
    Awaken awaken = new Awaken(player, hand, item, snapshot, cell, dormant.type(), GolemancyRuntime.registry().orElse(null), getActiveLevel(player));
    BlockStateRef replaced = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ()).state();
    AwakenVerdict verdict = StasisRules.awakenVerdict(assess(awaken, !replaced.isSolid(), replaced, placeAllowed(player, cell)));
    switch (verdict) {
      case READY -> deploy(awaken);
      case VOID -> crumble(awaken, null);
      default -> deny(player, verdict, snapshot);
    }
    return verdict;
  }

  private static @Nullable Hand handHolding(PlayerInventoryRef inventory, @Nullable PackedGolem item) {
    if (item == null) {
      return null;
    }
    for (Hand hand : Hand.values()) {
      if (GolemItems.packedGolemOf(inventory.hand(hand)).filter(item::equals).isPresent()) {
        return hand;
      }
    }
    return null;
  }

  void recall(PlayerRef player, GolemHandle handle) {
    Config config = getConfig();
    UUID owner = player.uuid();
    if (!GolemancyRules.unlocked(getActiveLevel(player), config.recallLevel) || !owner.equals(handle.owner())) {
      return;
    }
    if (handle.isRetired() || (!player.world().uid().equals(handle.entity().world().uid()) && !masterworked(player))) {
      warn(player, Text.key("adapt.golemancy.stasis.recall_unavailable"));
      return;
    }
    long now = System.currentTimeMillis();
    long cooldownMillis = config.recallCooldownSeconds * MILLIS_PER_SECOND;
    if (!recalls.tryStart(owner, now, cooldownMillis)) {
      long remaining = recalls.remainingMillis(owner, now);
      warn(player, Text.key("adapt.golemancy.stasis.recall_cooldown").withMarkup("seconds", String.valueOf((remaining + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND)));
      return;
    }
    HudStatus.cooldown(owner, this, now, cooldownMillis);
    packOnGolemThread(player, handle, PackRite.Ending.RECALL, () -> {
      recalls.cancel(owner);
      HudStatus.clear(owner, this, HudGlyph.COOLDOWN);
    });
  }

  void channel(PlayerRef player, GolemHandle handle, int ticks) {
    long now = System.currentTimeMillis();
    PackChannel channel = new PackChannel(player, handle, ticks, now);
    channelsByOwner.put(player.uuid(), channel);
    HudStatus.duration(player.uuid(), this, now, ticks * 50L);
    channelsByGolem.put(handle.entity().uuid(), channel);
    onGolemThread(channel, () -> {
      if (channel.isFinished()) {
        return;
      }
      PackShow show = show(player, handle, PackBeats.channelled(ticks), PackRite.Ending.CARRY);
      channel.show(show);
      face(handle.entity(), player);
      show.start();
      schedulePulse(channel);
    });
  }

  /** What players see of this pack: the statue, or the bare pack when effects are off. */
  PackShow show(PlayerRef player, GolemHandle handle, PackBeats beats, PackRite.Ending ending) {
    return PackRite.open(this, player, handle.entity(), handle.body(), beats, ending);
  }

  /** The closed statue standing in the cell a Dormant Golem was placed in, from this tick. */
  DeployRite statue(PlayerRef player, GolemBody body, Id plate, Loc at) {
    return DeployRite.open(this, player, body, plate, at, at.yaw());
  }

  void awaken(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    PackedGolem item = GolemItems.packedGolemOf(e.itemInHand()).orElse(null);
    GolemSnapshot snapshot = item == null ? null : GolemSnapshot.fromJson(item.state())
        .filter(read -> read.id().equals(item.golemId()) && read.owner().equals(item.owner()))
        .orElse(null);
    Loc at = e.block().location().add(0.5D, 0D, 0.5D).withRotation(player.location().yaw() + 180F, 0F);
    Awaken awaken = new Awaken(player, e.hand(), item, snapshot, at, e.itemInHand().type(), GolemancyRuntime.registry().orElse(null),
        getActiveLevel(player));
    if (item != null && snapshot != null && snapshot.body() == GolemBody.BONE && player.uuid().equals(item.owner())
        && roster(player).flatMap(known -> known.golem(item.golemId())).map(GolemRoster.GolemEntry::revoked).orElse(false)) {
      crumble(awaken, null);
      return;
    }
    AwakenVerdict verdict = StasisRules.awakenVerdict(assess(awaken, spaceClear(e), e.replacedState(), e.canBuild() && placeAllowed(player, awaken.at())));
    switch (verdict) {
      case READY -> deploy(awaken);
      case VOID -> crumble(awaken, null);
      default -> deny(player, verdict, snapshot);
    }
  }

  Optional<GolemRoster> roster(PlayerRef player) {
    PlayerProfile adaptPlayer = AdaptApi.players().find(player.uuid()).orElse(null);
    return adaptPlayer == null ? Optional.empty() : Optional.of(adaptPlayer.section(GolemRoster.section()));
  }

  Optional<GolemAnimusBinding> binding() {
    Skill<?> skill = getSkill();
    if (skill == null) {
      return Optional.empty();
    }
    for (Adaptation<?> sibling : skill.getAdaptations()) {
      if (sibling instanceof GolemAnimusBinding binding) {
        return Optional.of(binding);
      }
    }
    return Optional.empty();
  }

  boolean spaceClear(BlockPlaceEvent e) {
    return !e.replacedState().isSolid();
  }

  boolean worldEnabled(Loc at) {
    return at.world() != null && getSkill() != null && getSkill().isEnabled() && !AdaptApi.settings().isWorldBlacklisted(at.world().key());
  }

  boolean placeAllowed(PlayerRef player, Loc at) {
    return canBlockPlace(player, at);
  }

  /** The core held nothing: the statue in the placed cell rattles once and caves in, or only smokes without effects. */
  void voidFx(Awaken awaken, @Nullable DeployRite shown) {
    DeployRite rite = shown;
    if (rite == null) {
      GolemBody body = awaken.snapshot() == null ? GolemBody.IRON : awaken.snapshot().body();
      Id plate = awaken.snapshot() == null ? awaken.block() : GolemItems.dormantBlock(body, awaken.snapshot().copperStage(), awaken.snapshot().waxed());
      rite = statue(awaken.player(), body, plate, awaken.at());
    }
    rite.crumble();
  }

  private void schedulePulse(PackChannel channel) {
    if (!AdaptApi.scheduler().runEntity(channel.golem(), () -> pulse(channel), 1, () -> abort(channel, true))) {
      abort(channel, true);
    }
  }

  private void pulse(PackChannel channel) {
    if (channel.isFinished()) {
      return;
    }
    channel.pulsed(System.currentTimeMillis());
    if (!holds(channel)) {
      abort(channel, true);
      return;
    }
    hold(channel.golem(), channel.owner());
    channel.advance();
    if (channel.complete()) {
      complete(channel);
      return;
    }
    schedulePulse(channel);
  }

  private void hold(MobRef golem, PlayerRef owner) {
    golem.setTarget(null);
    golem.stopPathing();
    face(golem, owner);
  }

  private static void face(MobRef golem, PlayerRef owner) {
    Loc eyes = owner.isOnline() ? owner.eyeLocation() : null;
    if (eyes != null && eyes.sameWorld(golem.location())) {
      golem.lookAt(eyes);
    }
  }

  private boolean holds(PackChannel channel) {
    MobRef golem = channel.golem();
    PlayerRef owner = channel.owner();
    return golem.isValid() && !golem.isDead() && !channel.handle().isRetired()
        && owner.isOnline() && owner.isValid() && !owner.isDead()
        && AdaptApi.scheduler().owns(owner)
        && channel.withinReach(getConfig().channelAbortDistance * Mutations.strength(this, owner))
        && channel.stillHeld();
  }

  private void complete(PackChannel channel) {
    if (!channel.finish()) {
      return;
    }
    forget(channel);
    PackShow show = channel.show();
    show.commit();
    packShown(channel.owner(), channel.handle(), show, () -> {
    });
  }

  private void abort(PackChannel channel, boolean announce) {
    if (!channel.finish()) {
      return;
    }
    forget(channel);
    channel.show().abort();
    if (announce && channel.owner().isOnline()) {
      warn(channel.owner(), Text.key("adapt.golemancy.stasis.interrupted"));
    }
  }

  private void forget(PackChannel channel) {
    if (channelsByOwner.remove(channel.owner().uuid(), channel)) {
      HudStatus.clear(channel.owner().uuid(), this, HudGlyph.DURATION);
    }
    channelsByGolem.remove(channel.golem().uuid(), channel);
  }

  private boolean busy(UUID owner, UUID golem, long now) {
    return active(channelsByOwner, owner, now) || active(channelsByGolem, golem, now);
  }

  private boolean active(Map<UUID, PackChannel> channels, UUID key, long now) {
    PackChannel existing = channels.get(key);
    if (existing == null) {
      return false;
    }
    if (existing.isFinished()) {
      forget(existing);
      return false;
    }
    if (!existing.stale(now)) {
      return true;
    }
    onGolemThread(existing, () -> abort(existing, false));
    return false;
  }

  private void onGolemThread(PackChannel channel, Runnable task) {
    MobRef golem = channel.golem();
    if (AdaptApi.scheduler().owns(golem)) {
      task.run();
    } else if (!AdaptApi.scheduler().runEntity(golem, task, () -> lose(channel))) {
      lose(channel);
    }
  }

  private void lose(PackChannel channel) {
    channel.finish();
    forget(channel);
  }

  private void packOnGolemThread(PlayerRef player, GolemHandle handle, PackRite.Ending ending, Runnable refused) {
    AtomicBoolean claimed = new AtomicBoolean();
    Runnable gone = () -> {
      if (claimed.compareAndSet(false, true)) {
        refused.run();
        warn(player, Text.key("adapt.golemancy.message.gone"));
      }
    };
    Runnable packing = () -> {
      if (claimed.compareAndSet(false, true)) {
        PackShow show = show(player, handle, PackBeats.instant(), ending);
        face(handle.entity(), player);
        show.start();
        show.commit();
        packShown(player, handle, show, refused);
      }
    };
    if (!AdaptApi.scheduler().runEntity(handle.entity(), packing, gone)) {
      gone.run();
    }
  }

  private void packShown(PlayerRef player, GolemHandle handle, PackShow show, Runnable refused) {
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (registry == null || handle.isRetired()) {
      show.failed();
      refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
      return;
    }
    try {
      registry.pack(handle, show.sealed(), PRESENT_MILLIS).whenComplete((packing, failure) -> {
        if (failure != null || packing.isEmpty()) {
          show.failed();
          refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
          if (failure != null) {
            AdaptApi.log().error("Stasis could not pack golem " + handle.id() + " for " + player.name() + ".", failure);
          }
          return;
        }
        GolemRegistry.Packing packed = packing.get();
        GolemancyRuntime.reveal().ifPresent(reveal -> reveal.forget(handle));
        Runnable deliver = once(() -> registry.deliverPacked(player, packed.packed(), packed.item()));
        if (!AdaptApi.scheduler().runAt(packed.at(), deliver, DELIVER_GUARD_TICKS)) {
          deliver.run();
        }
        try {
          show.packed(deliver);
        } catch (RuntimeException effects) {
          deliver.run();
          AdaptApi.log().error("Packed golem " + handle.id() + " could not show its packing effects.", effects);
        }
      });
    } catch (Throwable failure) {
      show.failed();
      refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
      if (failure instanceof RuntimeException) {
        AdaptApi.log().error("Stasis could not pack golem " + handle.id() + " for " + player.name() + ".", failure);
        return;
      }
      throw failure;
    }
  }

  /** {@code task} the first time it runs and never again: the item is handed over once whichever path gets there first. */
  static Runnable once(Runnable task) {
    AtomicBoolean ran = new AtomicBoolean();
    return () -> {
      if (ran.compareAndSet(false, true)) {
        task.run();
      }
    };
  }

  private static void refuse(PlayerRef player, Runnable refused, Text message) {
    try {
      refused.run();
    } finally {
      warn(player, message);
    }
  }

  private AwakenCheck assess(Awaken awaken, boolean spaceClear, BlockStateRef replaced, boolean buildAllowed) {
    PlayerRef player = awaken.player();
    PackedGolem item = awaken.item();
    GolemSnapshot snapshot = awaken.snapshot();
    GolemRegistry registry = awaken.registry();
    GolemAnimusBinding binding = binding().orElse(null);
    Optional<GolemRoster> roster = registry == null || binding == null ? Optional.empty() : roster(player);
    Optional<GolemRoster.GolemEntry> entry = item == null ? Optional.empty() : roster.flatMap(known -> known.golem(item.golemId()));
    GolemRegistry.BindBlock block = registry == null || snapshot == null ? null : registry.awakenBlock(awaken.at(), snapshot).orElse(null);
    boolean bodyUnlocked = binding != null && snapshot != null && binding.bodyUnlocked(player, snapshot.body());
    boolean waterlogged = "true".equals(replaced.property("waterlogged"));
    return new AwakenCheck(snapshot != null, item != null && player.uuid().equals(item.owner()), worldEnabled(awaken.at()), awaken.level(),
        roster.isPresent(), entry.map(GolemRoster.GolemEntry::status).orElse(null), entry.filter(known -> !known.revoked() && known.holds(item.state())).isPresent(),
        bodyUnlocked, block, spaceClear, replaced.type(), waterlogged, snapshot == null ? null : snapshot.body(), buildAllowed);
  }

  private void deploy(Awaken awaken) {
    PlayerRef player = awaken.player();
    GolemSnapshot snapshot = awaken.snapshot();
    DeployRite rite = statue(player, snapshot.body(), GolemItems.dormantBlock(snapshot.body(), snapshot.copperStage(), snapshot.waxed()),
        awaken.at());
    Optional<GolemHandle> handle;
    try {
      handle = awaken.registry().awaken(player, awaken.at(), new GolemRegistry.Restore(awaken.item(), GolemRoster.Status.PACKED),
          (MobRef body) -> prepare(body, snapshot));
    } catch (Throwable failure) {
      rite.cancel();
      try {
        warn(player, Text.key("adapt.golemancy.stasis.awaken_failed"));
      } catch (Throwable undo) {
        failure.addSuppressed(undo);
      }
      if (failure instanceof RuntimeException) {
        AdaptApi.log().error("Stasis could not awaken golem " + snapshot.id() + " for " + player.name() + "; its Dormant Golem was kept.", failure);
        return;
      }
      throw failure;
    }
    if (handle.isEmpty()) {
      crumble(awaken, rite);
      return;
    }
    MobRef golem = handle.get().entity();
    golem.setHealth(awakenHealth(snapshot, GolemVitals.maxHealth(golem), awaken.level()));
    consumeOne(player.inventory(), awaken.hand(), awaken.item());
    player.saveData();
    rite.wake(golem);
    notify(player, Text.key("adapt.golemancy.stasis.awakened").withMarkup("body", String.valueOf(snapshot.body().displayName().resolve())));
  }

  private double awakenHealth(GolemSnapshot snapshot, double maximum, int level) {
    Config config = getConfig();
    double amount = GolemancyRules.unlocked(level, config.packedHealLevel) ? config.packedHealAmount : 0D;
    return StasisRules.packedHealth(snapshot.health(), maximum, snapshot.takenAt(), System.currentTimeMillis(), config.packedHealIntervalSeconds, amount);
  }

  private void crumble(Awaken awaken, @Nullable DeployRite shown) {
    PlayerRef player = awaken.player();
    if (awaken.registry() != null && awaken.item() != null) {
      awaken.registry().dissolveRevoked(awaken.item(), player.location());
    }
    consumeOne(player.inventory(), awaken.hand(), awaken.item());
    player.saveData();
    voidFx(awaken, shown);
    warn(player, Text.key("adapt.golemancy.stasis.void"));
  }

  private void deny(PlayerRef player, AwakenVerdict verdict, GolemSnapshot snapshot) {
    String body = snapshot == null ? "" : snapshot.body().displayName().resolve();
    switch (verdict) {
      case READY, VOID -> {
      }
      case UNREADABLE -> warn(player, Text.key("adapt.golemancy.stasis.unreadable"));
      case NOT_OWNER -> warn(player, Text.key("adapt.golemancy.stasis.not_owner"));
      case LOCKED -> warn(player, Text.key("adapt.golemancy.stasis.locked"));
      case UNAVAILABLE -> warn(player, Text.key("adapt.golemancy.binding.unavailable"));
      case BODY_LOCKED -> warn(player, Text.key("adapt.golemancy.stasis.body_locked").withMarkup("body", String.valueOf(body)));
      case CORE_NOT_ALLOWED -> warn(player, GolemFit.coreRefusal(snapshot.body(), snapshot.primaryCore()));
      case NO_ROOM -> warn(player, Text.key("adapt.golemancy.stasis.no_room"));
      case CHUNK_CAP -> warn(player, Text.key("adapt.golemancy.binding.chunk_cap").withMarkup("count", String.valueOf(GolemancyRuntime.settings().maxBoundGolemsPerChunk())));
      case SERVER_CAP -> warn(player, Text.key("adapt.golemancy.stasis.server_cap"));
      case PROTECTED -> warn(player, Text.key("adapt.golemancy.stasis.protected"));
    }
  }

  private static void prepare(MobRef body, GolemSnapshot snapshot) {
    body.setWeathering(snapshot.copperStage(), snapshot.waxed());
    CopperCare.restored(body, snapshot.copperStage());
    if (IRON_GOLEM.equals(body.type())) {
      body.setPlayerCreated(snapshot.playerCreated());
    }
  }

  private static void consumeOne(PlayerInventoryRef inventory, @Nullable Hand hand, PackedGolem item) {
    if (hand == null) {
      return;
    }
    ItemRef held = inventory.hand(hand);
    if (held.isEmpty() || GolemItems.packedGolemOf(held).filter(item::equals).isEmpty()) {
      return;
    }
    if (held.amount() > 1) {
      held.setAmount(held.amount() - 1);
      inventory.setHand(hand, held);
    } else {
      inventory.setHand(hand, AdaptApi.platform().host().items().empty());
    }
  }

  private static void notify(PlayerRef player, Text key) {
    AdaptApi.scheduler().runEntity(player, () -> HudStatus.show(player, TextFormat.AQUA + key.resolve()));
  }

  private static void warn(PlayerRef player, Text key) {
    AdaptApi.scheduler().runEntity(player, () -> HudStatus.show(player, TextFormat.RED + key.resolve()));
  }

  record Awaken(PlayerRef player, Hand hand, PackedGolem item, GolemSnapshot snapshot, Loc at, Id block, GolemRegistry registry, int level) {
  }

  private final class Packer implements GolemPacking.Packer {
    @Override
    public boolean packs(PlayerRef player) {
      return GolemStasis.this.packs(player);
    }

    @Override
    public void pack(PlayerRef player, GolemHandle handle) {
      GolemStasis.this.pack(player, handle);
    }

    @Override
    public boolean recalls(PlayerRef player) {
      return GolemStasis.this.recalls(player);
    }

    @Override
    public void recall(PlayerRef player, GolemHandle handle) {
      GolemStasis.this.recall(player, handle);
    }

    @Override
    public boolean recallsAcrossWorlds(PlayerRef player) {
      return masterworked(player);
    }
  }

  @ConfigDescription("Pack your bound golems into Dormant Golem blocks with the Crook and place the block to wake them anywhere, with their cores, runes, cargo and health intact.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Seconds you channel to pack a golem, by Stasis level from level 1 upward. 0 packs at once. Values load between 0 and 30.", impact = "Lower values pack golems faster.")
    List<Double> channelSecondsByLevel = new ArrayList<>(List.of(1.5, 0.0, 0.0));
    @ConfigDoc(value = "Blocks you and the golem can be apart before a packing channel breaks. Values below 0 load as 0.", impact = "Higher values let you move farther while packing.")
    double channelAbortDistance = 4;
    @ConfigDoc(value = "Stasis level at which packed golems heal for the time they spend packed.", impact = "Lower values unlock packed healing sooner.")
    int packedHealLevel = 2;
    @ConfigDoc(value = "Health a packed golem heals for each packedHealIntervalSeconds it spent packed, added when it awakens and never above its maximum health. Values below 0 load as 0.", impact = "Higher values wake packed golems healthier.")
    double packedHealAmount = 1;
    @ConfigDoc(value = "Seconds a golem must stay packed for each packedHealAmount of healing. Values below 1 load as 1.", impact = "Lower values heal packed golems faster.")
    int packedHealIntervalSeconds = 10;
    @ConfigDoc(value = "Stasis level at which Pocket Roster lets you recall a loaded golem in your world from the Roster GUI.", impact = "Lower values unlock Pocket Roster sooner.")
    int recallLevel = 3;
    @ConfigDoc(value = "Seconds after a Pocket Roster recall before you can recall another golem. Values load clamped to 0 through 60.", impact = "Lower values let you recall golems more often.")
    int recallCooldownSeconds = 60;

    public Config() {
      costFactor = 0.6;
      initialCost = 2;
      baseCost = 3;
      maxLevel = 3;
      requires = new ArrayList<>(List.of("adapt:golem/animus_binding@2"));
    }
  }
}
