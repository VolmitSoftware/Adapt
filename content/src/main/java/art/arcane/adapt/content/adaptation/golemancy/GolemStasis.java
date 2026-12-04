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
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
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
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemScale;
import art.arcane.adapt.content.golem.GolemSnapshot;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.DormantGolemPlacement;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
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
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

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
  private static final double RISE_FROM_SCALE = 0.1D;
  private static final long MILLIS_PER_SECOND = 1_000L;
  private static final int TICKS_PER_SECOND = 20;
  private static final int MAX_RECALL_COOLDOWN_SECONDS = 60;
  private static final int CHANNEL_SOUND_INTERVAL_TICKS = 10;
  private static final int ACCENT_INTERVAL_TICKS = 4;
  private static final int STATUE_TICKS = 30;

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
    loadedConfig.awakenRiseTicks = Math.max(0, loadedConfig.awakenRiseTicks);
  }

  boolean packs(PlayerRef player) {
    return getActiveLevel(player) >= 1;
  }

  boolean recalls(PlayerRef player) {
    return GolemancyRules.unlocked(getActiveLevel(player), getConfig().recallLevel);
  }

  void pack(PlayerRef player, GolemHandle handle) {
    int level = getActiveLevel(player);
    if (level < 1 || !player.uuid().equals(handle.owner())) {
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
    packOnGolemThread(player, handle, () -> {
    });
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
    packOnGolemThread(player, handle, () -> {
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
    channelFx(player, channel);
    schedulePulse(channel);
  }

  void awaken(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    PackedGolem item = GolemItems.packedGolemOf(e.itemInHand()).orElse(null);
    GolemSnapshot snapshot = item == null ? null : GolemSnapshot.fromJson(item.state())
        .filter(read -> read.id().equals(item.golemId()) && read.owner().equals(item.owner()))
        .orElse(null);
    Loc at = e.block().location().add(0.5D, 0D, 0.5D).withRotation(player.location().yaw() + 180F, 0F);
    Awaken awaken = new Awaken(player, e.hand(), item, snapshot, at, GolemancyRuntime.registry().orElse(null), getActiveLevel(player));
    if (item != null && snapshot != null && snapshot.body() == GolemBody.BONE && player.uuid().equals(item.owner())
        && roster(player).flatMap(known -> known.golem(item.golemId())).map(GolemRoster.GolemEntry::revoked).orElse(false)) {
      crumble(awaken);
      return;
    }
    AwakenVerdict verdict = StasisRules.awakenVerdict(assess(awaken, e));
    switch (verdict) {
      case READY -> deploy(awaken);
      case VOID -> crumble(awaken);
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

  void channelFx(PlayerRef player, PackChannel channel) {
    MobRef golem = channel.golem();
    FxAttach attached = Fx.attach(this, golem, new FxCue(GolemancyDeclarations.CUE_PACK_CHANNEL, FxArgs.builder()
        .integer("ticks", channel.durationTicks()).text("body", channel.handle().body().name())
        .number("height", golem.height()).build()), FxKind.AESTHETIC, player);
    if (attached != null && attached.active()) {
      channel.attach(attached);
      return;
    }
    ParticleSpec bodyParticle = bodyParticle(channel.handle().body());
    double height = golem.height();
    RitualLooks.Look look = RitualLooks.packing(this, golem, channel.durationTicks(), player);
    FxTimeline timeline = timeline(golem, FxKind.AESTHETIC, player)
        .duration(channel.durationTicks())
        .priority(FxPriority.TRANSITION)
        .cullRadius(24D)
        .frame((fx, tick, progress) -> {
          look.step(tick, progress);
          if (tick % ACCENT_INTERVAL_TICKS == 0) {
            fx.particle(bodyParticle, 1, 0D, height * 0.5D, 0D, 0.2D, 0.01D);
          }
          if (tick % CHANNEL_SOUND_INTERVAL_TICKS == 0) {
            fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.7F, 0.8F + ((float) progress * 0.8F));
          }
        });
    timeline.start();
    channel.attach(timeline, look);
  }

  /** The golem shrinks toward its statue over the channel, where the platform registers statue blocks. */
  private void shrink(PackChannel channel) {
    if (!statues()) {
      return;
    }
    MobRef golem = channel.golem();
    GolemScale.stepToward(golem, GolemScale.STATUE_SCALE, channel.progress());
  }

  /** Stands the body's registered statue block where the golem was packed for a beat, as the item leaves for the owner. */
  private void standStatue(Loc at, GolemBody body) {
    if (!statues()) {
      return;
    }
    CustomBlock.Definition<CustomBlock.Plain> statue = GolemancyDeclarations.statueOf(GolemItems.dormantBlock(body, 0, false));
    if (statue == null) {
      return;
    }
    AdaptApi.scheduler().runAt(at, () -> {
      BlockRef cell = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
      if (cell.isAir() && statue.place(cell, STATUE_TICKS)) {
        statue.setState(cell, "facing", Math.floorMod(Math.round(at.yaw() / 90F), 4));
      }
    });
  }

  private static boolean statues() {
    return Declarations.registered();
  }

  void packFx(PlayerRef player, Loc at, GolemBody body) {
    standStatue(at, body);
    cue(at, new FxCue(GolemancyDeclarations.CUE_STASIS, FxArgs.builder().text("body", body.name()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.REVERSE_PORTAL, 24, 0.5D)
        .burst(bodyParticle(body), 10, 0.4D)
        .sound(Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.8F, 1.4F));
  }

  void awakenFx(PlayerRef player, MobRef golem) {
    cue(golem, FxCue.of(GolemancyDeclarations.CUE_WAKE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.END_ROD, 20, 0.5D)
        .burst(Particles.REVERSE_PORTAL, 16, 0.4D)
        .sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8F, 1.2F)
        .sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.5F, 1.6F));
  }

  void crumbleFx(PlayerRef player) {
    cue(player, new FxCue(GolemancyDeclarations.CUE_CORE_CRUMBLE, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 10, 0.3D)
            .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.5F, 1.4F));
  }

  void rise(PlayerRef player, MobRef golem, GolemBody body) {
    int ticks = getConfig().awakenRiseTicks;
    if (ticks <= 0) {
      return;
    }
    double target = GolemScale.target(body);
    GolemScale.stepTo(golem, RISE_FROM_SCALE, target, 0D);
    if (Declarations.registered()) {
      cue(golem, new FxCue(GolemancyDeclarations.CUE_RISE, FxArgs.builder().integer("ticks", ticks)
          .text("body", body.name()).number("height", golem.height()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
          player, (FxEmitter ignored) -> {
          });
    }
    RitualLooks.Look look = Declarations.registered() ? RitualLooks.Look.NONE : RitualLooks.rising(this, golem, ticks, player);
    scheduleRise(golem, target, 1, ticks, look);
  }

  private void scheduleRise(MobRef golem, double target, int step, int ticks, RitualLooks.Look look) {
    if (!AdaptApi.scheduler().runEntity(golem, () -> riseStep(golem, target, step, ticks, look), 1, look::end)) {
      look.end();
    }
  }

  private void riseStep(MobRef golem, double target, int step, int ticks, RitualLooks.Look look) {
    if (!golem.isValid()) {
      look.end();
      return;
    }
    double progress = (double) step / ticks;
    GolemScale.stepTo(golem, RISE_FROM_SCALE, target, progress);
    look.step(step, progress);
    if (step >= ticks) {
      GolemScale.clearStep(golem);
      look.end();
      return;
    }
    scheduleRise(golem, target, step + 1, ticks, look);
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
    hold(channel.golem());
    channel.advance();
    shrink(channel);
    if (channel.complete()) {
      complete(channel);
      return;
    }
    schedulePulse(channel);
  }

  private void hold(MobRef golem) {
    golem.setTarget(null);
    golem.stopPathing();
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
    packNow(channel.owner(), channel.handle(), () -> unshrink(channel));
  }

  private void abort(PackChannel channel, boolean announce) {
    if (!channel.finish()) {
      return;
    }
    forget(channel);
    unshrink(channel);
    if (announce && channel.owner().isOnline()) {
      warn(channel.owner(), Text.key("adapt.golemancy.stasis.interrupted"));
    }
  }

  private static void unshrink(PackChannel channel) {
    MobRef golem = channel.golem();
    if (!statues() || !golem.isValid()) {
      return;
    }
    if (AdaptApi.scheduler().owns(golem)) {
      GolemScale.clearStep(golem);
    } else {
      AdaptApi.scheduler().runEntity(golem, () -> GolemScale.clearStep(golem));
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

  private void packOnGolemThread(PlayerRef player, GolemHandle handle, Runnable refused) {
    AtomicBoolean claimed = new AtomicBoolean();
    Runnable gone = () -> {
      if (claimed.compareAndSet(false, true)) {
        refused.run();
        warn(player, Text.key("adapt.golemancy.message.gone"));
      }
    };
    Runnable packing = () -> {
      if (claimed.compareAndSet(false, true)) {
        packNow(player, handle, refused);
      }
    };
    if (!AdaptApi.scheduler().runEntity(handle.entity(), packing, gone)) {
      gone.run();
    }
  }

  private void packNow(PlayerRef player, GolemHandle handle, Runnable refused) {
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (registry == null || handle.isRetired()) {
      refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
      return;
    }
    try {
      registry.pack(handle).whenComplete((packing, failure) -> {
        if (failure != null) {
          refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
          AdaptApi.log().error("Stasis could not pack golem " + handle.id() + " for " + player.name() + ".", failure);
          return;
        }
        if (packing.isEmpty()) {
          refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
          return;
        }
        GolemRegistry.Packing packed = packing.get();
        registry.deliverPacked(player, packed.packed(), packed.item());
        GolemancyRuntime.reveal().ifPresent(reveal -> reveal.forget(handle));
        try {
          packFx(player, packed.at(), packed.snapshot().body());
        } catch (RuntimeException effects) {
          AdaptApi.log().error("Packed golem " + handle.id() + " could not show its packing effects.", effects);
        }
      });
    } catch (Throwable failure) {
      refuse(player, refused, Text.key("adapt.golemancy.stasis.pack_failed"));
      if (failure instanceof RuntimeException) {
        AdaptApi.log().error("Stasis could not pack golem " + handle.id() + " for " + player.name() + ".", failure);
        return;
      }
      throw failure;
    }
  }

  private static void refuse(PlayerRef player, Runnable refused, Text message) {
    try {
      refused.run();
    } finally {
      warn(player, message);
    }
  }

  private AwakenCheck assess(Awaken awaken, BlockPlaceEvent e) {
    PlayerRef player = awaken.player();
    PackedGolem item = awaken.item();
    GolemSnapshot snapshot = awaken.snapshot();
    GolemRegistry registry = awaken.registry();
    GolemAnimusBinding binding = binding().orElse(null);
    Optional<GolemRoster> roster = registry == null || binding == null ? Optional.empty() : roster(player);
    Optional<GolemRoster.GolemEntry> entry = item == null ? Optional.empty() : roster.flatMap(known -> known.golem(item.golemId()));
    GolemRegistry.BindBlock block = registry == null || snapshot == null ? null : registry.awakenBlock(awaken.at(), snapshot).orElse(null);
    boolean bodyUnlocked = binding != null && snapshot != null && binding.bodyUnlocked(player, snapshot.body());
    BlockStateRef replaced = e.replacedState();
    boolean waterlogged = "true".equals(replaced.property("waterlogged"));
    return new AwakenCheck(snapshot != null, item != null && player.uuid().equals(item.owner()), worldEnabled(awaken.at()), awaken.level(),
        roster.isPresent(), entry.map(GolemRoster.GolemEntry::status).orElse(null), entry.filter(known -> !known.revoked() && known.holds(item.state())).isPresent(),
        bodyUnlocked, block, spaceClear(e), replaced.type(), waterlogged, snapshot == null ? null : snapshot.body(),
        e.canBuild() && placeAllowed(player, awaken.at()));
  }

  private void deploy(Awaken awaken) {
    PlayerRef player = awaken.player();
    GolemSnapshot snapshot = awaken.snapshot();
    Optional<GolemHandle> handle;
    try {
      handle = awaken.registry().awaken(player, awaken.at(), new GolemRegistry.Restore(awaken.item(), GolemRoster.Status.PACKED),
          body -> prepare(body, snapshot));
    } catch (Throwable failure) {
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
      crumble(awaken);
      return;
    }
    MobRef golem = handle.get().entity();
    golem.setHealth(awakenHealth(snapshot, GolemVitals.maxHealth(golem), awaken.level()));
    consumeOne(player.inventory(), awaken.hand(), awaken.item());
    player.saveData();
    rise(player, golem, snapshot.body());
    awakenFx(player, golem);
    notify(player, Text.key("adapt.golemancy.stasis.awakened").withMarkup("body", String.valueOf(snapshot.body().displayName().resolve())));
  }

  private double awakenHealth(GolemSnapshot snapshot, double maximum, int level) {
    Config config = getConfig();
    double amount = GolemancyRules.unlocked(level, config.packedHealLevel) ? config.packedHealAmount : 0D;
    return StasisRules.packedHealth(snapshot.health(), maximum, snapshot.takenAt(), System.currentTimeMillis(), config.packedHealIntervalSeconds, amount);
  }

  private void crumble(Awaken awaken) {
    PlayerRef player = awaken.player();
    if (awaken.registry() != null && awaken.item() != null) {
      awaken.registry().dissolveRevoked(awaken.item(), player.location());
    }
    consumeOne(player.inventory(), awaken.hand(), awaken.item());
    player.saveData();
    crumbleFx(player);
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

  private static void consumeOne(PlayerInventoryRef inventory, Hand hand, PackedGolem item) {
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

  private static ParticleSpec bodyParticle(GolemBody body) {
    return switch (body) {
      case FROST -> Particles.SNOWFLAKE;
      case COPPER -> Particles.WAX_ON;
      case IRON, BONE -> Particles.ASH;
    };
  }

  private static void notify(PlayerRef player, Text key) {
    AdaptApi.scheduler().runEntity(player, () -> HudStatus.show(player, TextFormat.AQUA + key.resolve()));
  }

  private static void warn(PlayerRef player, Text key) {
    AdaptApi.scheduler().runEntity(player, () -> HudStatus.show(player, TextFormat.RED + key.resolve()));
  }

  private record Awaken(PlayerRef player, Hand hand, PackedGolem item, GolemSnapshot snapshot, Loc at, GolemRegistry registry, int level) {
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
    List<Double> channelSecondsByLevel = new ArrayList<>(List.of(2.0, 0.0, 0.0));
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
    @ConfigDoc(value = "Ticks an awakened golem takes to rise from a tenth of a block to its bound size. 0 skips the rise.", impact = "Higher values make the rise slower.")
    int awakenRiseTicks = 20;

    public Config() {
      costFactor = 0.6;
      initialCost = 2;
      baseCost = 3;
      maxLevel = 3;
      requires = new ArrayList<>(List.of("adapt:golem/animus_binding@2"));
    }
  }
}
