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

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.content.item.RegisteredItems;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;

public class ArchitectWirelessRedstone extends SimpleAdaptation<ArchitectWirelessRedstone.Config> {
  private static final Rgb SIGNAL_RED = new Rgb(255, 40, 40);
  public static final Id ID = Id.adapt("architect/wireless_redstone");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.architectwirelessredstone.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);

  private static final int MAX_SCHEDULE_ATTEMPTS = 3;
  private static final long ARC_ORIGIN_MILLIS = 2000L;
  private static final long SHUTDOWN_RESTORATION_TIMEOUT_MILLIS = 3000L;
  private static final Map<ArchitectRedstonePulse.Emitter, Long> SHUTDOWN_RESTORATION_OWNERS =
      new ConcurrentHashMap<>();
  private static final AtomicLong NEXT_RUNTIME_GENERATION = new AtomicLong();
  private static final BlockFace[] PULSE_NEIGHBOURS = {
      BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST
  };
  private final Map<UUID, ArcOrigin> arcOrigins = new ConcurrentHashMap<>();
  private static final Id REDSTONE_TORCH = Id.minecraft("redstone_torch");
  private static final Id NOTE_BLOCK = Id.minecraft("note_block");
  private static final Id REDSTONE_LAMP = Id.minecraft("redstone_lamp");
  private static final String LIT = "lit";
  private static final String POWER = "power";
  private static final String OPEN = "open";
  private static final String POWERED = "powered";
  /** Every vanilla analogue power property runs from 0 to 15. */
  private static final int MAX_POWER = 15;

  /**
   * The remote rides on a redstone torch, so its pulse cooldown lives in the
   * bound torch's own group. A remote on cooldown must never gray out or block
   * placing ordinary redstone torches.
   */
  private final ItemCooldowns pulseCd = ItemCooldowns.forItem(BoundRedstoneTorch.ITEM).ownedBy(this);
  private final ArchitectRedstonePulse pulses = new ArchitectRedstonePulse();
  private final Set<UUID> pendingPulsePlayers = ConcurrentHashMap.newKeySet();
  private final long runtimeGeneration = NEXT_RUNTIME_GENERATION.incrementAndGet();

  public ArchitectWirelessRedstone() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.ITEM_COOLDOWN_GROUPS, "no cooldown sweep on the item"));
    registerConfiguration(ArchitectWirelessRedstone.Config.class);
    registerItem(BoundRedstoneTorch.ITEM);
    registerGiveItem(Id.adapt("architect/bound_redstone_torch"), () -> BoundRedstoneTorch.create(new BoundRedstoneTorch.Data(null, null)));
    setIcon(REDSTONE_TORCH);
    registerRecipe(RecipeSpec.shapeless(Id.adapt("remote-redstone-torch"), List.of(Ingredient.of(REDSTONE_TORCH), Ingredient.of(Id.minecraft("target")), Ingredient.of(Id.minecraft("ender_pearl"))), BoundRedstoneTorch.create(new BoundRedstoneTorch.Data(null, null))));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("redstone"))
        .key("challenge_architect_wireless_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("redstone"))
            .key("challenge_architect_wireless_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_wireless_100", "architect.wireless-redstone.pulses", 100, 300);
    registerMilestone("challenge_architect_wireless_5k", "architect.wireless-redstone.pulses", 5000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SNEAK);
  }

  @Override
  public void addStats(int level, StatLines element) {
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void onPlaceBlock(BlockPlaceEvent event) {
    ItemRef item = event.itemInHand();
    if (BoundRedstoneTorch.hasItemData(item) && isRedstoneTorch(item)) {
      event.setBuild(false);
      event.setCancelled(true);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onPlayerInteract(PlayerInteractEvent event) {
    if (event.hand() != Hand.MAIN_HAND && event.hand() != Hand.OFF_HAND) {
      return;
    }

    ItemRef itemInHand = event.item();
    if (itemInHand == null || !isRedstoneTorch(itemInHand)
        || !BoundRedstoneTorch.hasItemData(itemInHand) || BlockClicks.opensBlock(event)) {
      return;
    }

    boolean vetoed = vetoes(event);

    PlayerRef player = event.player();
    withPlayerThread(player, () -> {
      if (resolveInteractContext(player, player.location()) == null) {
        return;
      }

      boolean canUseInCreative = AdaptApi.settings().adaptationsInCreative();
      boolean inCreative = player.gameMode() == GameMode.CREATIVE;
      if (inCreative && !canUseInCreative) {
        return;
      }

      if (vetoed) {
        return;
      }

      if (BoundRedstoneTorch.ensureCooldownGroup(itemInHand)) {
        player.inventory().setHand(event.hand(), itemInHand);
      }

      switch (event.action()) {
        case LEFT_CLICK_BLOCK, LEFT_CLICK_AIR -> handleLeftClick(event, player);
        case RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK -> handleRightClick(event, player);
        default -> {
        }
      }
    });
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void onChunkUnload(ChunkEvent event) {
    if (event.phase() != ChunkEvent.Phase.UNLOAD) {
      return;
    }
    WorldRef world = event.world();
    UUID worldId = world.uid();
    int chunkX = event.chunk().x();
    int chunkZ = event.chunk().z();
    for (ArchitectRedstonePulse.Emitter emitter : pulses.emitters()) {
      if (!emitter.isInChunk(worldId, chunkX, chunkZ)) {
        continue;
      }
      ArchitectRedstonePulse.Restoration restoration = pulses.cancel(emitter);
      if (restoration != null) {
        restoreEmitter(world, restoration);
      }
    }
  }

  /**
   * Binding (a left click) acts on the clicked block, so a denied block use stops it. A pulse (a right click) acts on the
   * bound block, which the pulse checks itself, so only a denied item use stops it: a right click that lands on a block
   * whose use is denied (Bukkit reports the item use on a looked-at block that way) still pulses.
   */
  static boolean vetoes(PlayerInteractEvent event) {
    return switch (event.action()) {
      case RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK -> event.useItem() == UseResult.DENY;
      default -> event.isUseDenied();
    };
  }

  private boolean isRedstoneTorch(ItemRef item) {
    return RegisteredItems.baseOrRegistered(item, BoundRedstoneTorch.ITEM);
  }

  private void handleLeftClick(PlayerInteractEvent event, PlayerRef player) {
    if (!(!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_REMOTE_LINK) ? BindingRoute.down(player, ArchitectDeclarations.BIND_REMOTE_LINK) : player.isSneaking()) || event.hand() != Hand.MAIN_HAND) {
      return;
    }

    if (event.action() == InteractAction.LEFT_CLICK_BLOCK) {
      event.setUseItem(UseResult.DENY);
      event.setUseBlock(UseResult.DENY);
    }

    BindingRequest binding = createBindingRequest(event, player);
    if (binding == null) {
      showPulseFailure(player);
      return;
    }

    if (!AdaptApi.scheduler().runAt(binding.target(), () -> validateBindingTarget(player, binding))) {
      IllegalStateException failure = new IllegalStateException(
          "Failed to schedule Architect Redstone Remote binding target validation at "
              + binding.target());
      AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
      showPulseFailure(player);
    }
  }

  private BindingRequest createBindingRequest(PlayerInteractEvent event, PlayerRef player) {
    BlockRef target = event.clickedBlock();
    BlockFace face = event.clickedFace();
    if (target == null || !ArchitectRedstonePulse.isBindableFace(face)) {
      return null;
    }

    Loc targetLocation = target.location();
    WorldRef world = targetLocation.world();
    if (!isValidHeight(world, target.y())) {
      return null;
    }

    int handSlot = player.inventory().heldSlot();
    ItemRef handSnapshot = player.inventory().mainHand().copy();
    return new BindingRequest(targetLocation, face, handSlot, handSnapshot);
  }

  private void validateBindingTarget(PlayerRef player, BindingRequest binding) {
    if (!isRuntimeRegistered() || worldBlacklisted(binding.target().world())
        || binding.target().world().blockAt(binding.target()).type().isAir()) {
      showPulseFailure(player);
      return;
    }

    if (!AdaptApi.scheduler().runEntity(player, () -> authorizeAndLinkTorch(player, binding))) {
      IllegalStateException failure = new IllegalStateException(
          "Failed to schedule Architect Redstone Remote binding authorization for "
              + player.uuid());
      AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
      showPulseFailure(player);
    }
  }

  private void authorizeAndLinkTorch(PlayerRef player, BindingRequest binding) {
    ItemRef hand = player.inventory().mainHand();
    boolean canUseInCreative = AdaptApi.settings().adaptationsInCreative();
    if (!isRuntimeRegistered() || !player.isOnline() || !(!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_REMOTE_LINK) ? BindingRoute.down(player, ArchitectDeclarations.BIND_REMOTE_LINK) : player.isSneaking())
        || (player.gameMode() == GameMode.CREATIVE && !canUseInCreative)
        || player.inventory().heldSlot() != binding.handSlot()
        || !sameStack(hand, binding.handSnapshot())
        || resolveInteractContext(player, binding.target()) == null
        || !canBlockPlace(player, binding.target())) {
      showPulseFailure(player);
      return;
    }

    linkTorch(player, binding);
  }

  private static boolean sameStack(ItemRef first, ItemRef second) {
    return first.amount() == second.amount() && first.isSimilar(second);
  }

  private void linkTorch(PlayerRef player, BindingRequest binding) {
    Loc targetLocation = binding.target();
    ItemRef hand = player.inventory().mainHand();
    AtomicBoolean defaultConsumed = new AtomicBoolean();
    boolean paymentAllowed = payItemCost(player, "bind", AdaptApi.platform().host().items().create(REDSTONE_TORCH, 1), 1, () -> {
      createBoundTorch(player, hand, binding, true);
      defaultConsumed.set(true);
      return true;
    });
    if (!paymentAllowed) {
      showPulseFailure(player);
      return;
    }

    if (shouldCreateProviderBoundOutput(paymentAllowed, defaultConsumed.get())) {
      createBoundTorch(player, hand, binding, false);
    }

    Loc targetCenter = targetLocation.add(0.5D, 0.5D, 0.5D);
    Vec3 eye = player.eyeLocation().position();
    cue(targetCenter, new FxCue(ArchitectDeclarations.Cues.SIGNAL_BIND, towards(targetCenter.position(), eye).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          Looks.tetherRig(this, player.eyeLocation().add(0D, -0.3D, 0D), targetCenter, 12, SIGNAL_RED, FxKind.AESTHETIC,
              player);
          TradeLooks.frameRig(this, targetCenter, Vec3.UP, TradeLooks.Frame.BLUEPRINT, 0.8D, 0.55D, 0D, 12, SIGNAL_RED,
              FxKind.AESTHETIC, player);
          fallback.chord(Sounds.ENTITY_ENDER_EYE_DEATH, 0.2F, 0.48F, Sounds.BLOCK_BEACON_POWER_SELECT, 0.4F, 1.6F);
        });
  }

  /** The offset from {@code at} to {@code from} as cue arguments {@code dx}, {@code dy} and {@code dz}. */
  static FxArgs.Builder towards(Vec3 at, Vec3 from) {
    return FxArgs.builder().number("dx", from.x() - at.x()).number("dy", from.y() - at.y()).number("dz", from.z() - at.z());
  }

  private void createBoundTorch(
      PlayerRef player,
      ItemRef hand,
      BindingRequest binding,
      boolean consumeDefault
  ) {
    if (consumeDefault && hand.amount() == 1) {
      BoundRedstoneTorch.setData(hand, binding.target(), binding.face());
      player.inventory().setMainHand(hand);
      return;
    }

    if (consumeDefault) {
      hand.setAmount(hand.amount() - 1);
      player.inventory().setMainHand(hand);
    }
    ItemRef torch = BoundRedstoneTorch.withData(binding.target(), binding.face());
    player.inventory().addItem(torch)
        .forEach(item -> player.world().dropItemNaturally(player.location().position(), item));
  }

  static boolean shouldCreateProviderBoundOutput(boolean paymentAllowed, boolean defaultConsumed) {
    return paymentAllowed && !defaultConsumed;
  }

  private void handleRightClick(PlayerInteractEvent event, PlayerRef player) {
    if (preferenceEnabled(player, SNEAK) && !player.isSneaking()) {
      return;
    }
    if (event.action() == InteractAction.RIGHT_CLICK_BLOCK) {
      event.setUseItem(UseResult.DENY);
      event.setUseBlock(UseResult.DENY);
    }

    UUID playerId = player.uuid();
    if (hasCooldown(player) || !pendingPulsePlayers.add(playerId)) {
      cue(player.eyeLocation(), new FxCue(ArchitectDeclarations.Cues.REMOTE_FIZZLE,
              FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.TRANSITION,
          FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
              .burst(Particles.SMOKE, 1, 0.05D)
              .sound(Sounds.BLOCK_REDSTONE_TORCH_BURNOUT, 0.1F, 0.9F));
      return;
    }

    try {
      triggerPulse(player, event.item());
    } catch (RuntimeException | Error error) {
      rejectPulse(player);
      throw error;
    }
    ItemRef offHand = player.inventory().offHand();
    if (event.hand() == Hand.MAIN_HAND && masterworked(player) && BoundRedstoneTorch.getBinding(offHand) != null) {
      triggerPulse(player, offHand);
    }
  }

  private boolean hasCooldown(PlayerRef player) {
    return !pulseCd.isReady(player, getConfig().cooldown);
  }

  private record ArcOrigin(Vec3 from, long untilMillis) {
  }

  public void triggerPulse(PlayerRef player, ItemRef item) {
    BoundRedstoneTorch.Data data = BoundRedstoneTorch.getBinding(item);
    sendPulse(player, data == null ? null : resolveBinding(data.getLocation(), data.getFace(), true));
  }

  /**
   * Pulses {@code component} through {@code face} as a remote bound to it would, with the same checks, cooldown and
   * feedback, and the signal arc drawn from {@code arcFrom}.
   */
  public void pulseAt(PlayerRef player, BlockRef component, BlockFace face, Vec3 arcFrom) {
    arcOrigins.put(player.uuid(), new ArcOrigin(arcFrom, System.currentTimeMillis() + ARC_ORIGIN_MILLIS));
    sendPulse(player, resolveBinding(component.location(), face, false));
  }

  private void sendPulse(PlayerRef player, @Nullable PulseBinding binding) {
    if (binding == null) {
      rejectPulse(player);
      return;
    }

    binding.target().world().loadChunkAsync(binding.target().chunkX(), binding.target().chunkZ())
        .whenComplete((loaded, error) -> {
          if (error != null) {
            AdaptApi.log().error("Failed to load an Architect Redstone Remote bound chunk at "
                + binding.target(), null);
            AdaptApi.log().error("ArchitectWirelessRedstone failed", error);
            rejectPulse(player);
            return;
          }
          if (!AdaptApi.scheduler().runAt(binding.target(), () -> validateTargetAndSchedulePulse(player, binding))) {
            IllegalStateException failure = new IllegalStateException(
                "Failed to schedule Architect Redstone Remote target validation at " + binding.target());
            AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
            rejectPulse(player);
          }
        });
  }

  private void validateTargetAndSchedulePulse(PlayerRef player, PulseBinding binding) {
    if (!isRuntimeRegistered()
        || (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(player)
        || !AdaptApi.scheduler().ownsArea(binding.target(), 1.0D, 1.0D)))
        || binding.target().world().blockAt(binding.target()).type().isAir()) {
      rejectPulse(player);
      return;
    }

    if (!AdaptApi.scheduler().runEntity(player, () -> authorizeAndSchedulePulse(player, binding))) {
      IllegalStateException failure = new IllegalStateException(
          "Failed to schedule Architect Redstone Remote authorization for " + player.uuid());
      AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
      rejectPulse(player);
    }
  }

  private void authorizeAndSchedulePulse(PlayerRef player, PulseBinding binding) {
    if (!isRuntimeRegistered() || !player.isOnline()
        || (AdaptApi.scheduler().isRegionized()
        && !AdaptApi.scheduler().ownsArea(binding.target(), 1.0D, 1.0D))
        || resolveInteractContext(player, player.location()) == null
        || !canInteract(player, binding.target())
        || !canBlockPlace(player, binding.target())) {
      rejectPulse(player);
      return;
    }

    if (!AdaptApi.scheduler().runAt(binding.target(), () -> beginPulse(player, binding))) {
      IllegalStateException failure = new IllegalStateException(
          "Failed to schedule Architect Redstone Remote pulse at " + binding.emitter());
      AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
      rejectPulse(player);
    }
  }

  private @Nullable PulseBinding resolveBinding(@Nullable Loc stored, @Nullable BlockFace face, boolean toggle) {
    if (stored == null || !isFinite(stored) || !stored.world().isLoaded()
        || !ArchitectRedstonePulse.isBindableFace(face)) {
      return null;
    }

    WorldRef world = stored.world();
    int targetX = stored.blockX();
    int targetY = stored.blockY();
    int targetZ = stored.blockZ();
    Loc targetLocation = new Loc(world, targetX, targetY, targetZ);
    if (worldBlacklisted(world) || !isValidHeight(world, targetY)
        || !world.isInsideBorder(targetLocation.add(0.5D, 0.5D, 0.5D).position())) {
      return null;
    }

    ArchitectRedstonePulse.Emitter emitter = ArchitectRedstonePulse.emitter(
        world.uid(), targetX, targetY, targetZ);
    return emitter == null ? null : new PulseBinding(targetLocation, face, emitter, toggle);
  }

  private static boolean isFinite(Loc location) {
    return Double.isFinite(location.x()) && Double.isFinite(location.y()) && Double.isFinite(location.z());
  }

  /**
   * A remote toggles a bound lamp, copper bulb, door, trapdoor or fence gate, or those touching the bound block, and
   * leaves them so. Anything else, and every pulse sent without a remote, gets a real redstone signal where the platform
   * can give that block one; otherwise the bound block itself, or the redstone components touching it, are driven for the pulse
   * window. No block is ever placed or swapped; only block data flips.
   */
  private void beginPulse(PlayerRef player, PulseBinding binding) {
    if (!isRuntimeRegistered()
        || (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(player)
        || !AdaptApi.scheduler().ownsArea(binding.target(), 1.0D, 1.0D)))
        || !claimEmitterForCurrentRuntime(binding.emitter())) {
      rejectPulse(player);
      return;
    }

    WorldRef world = binding.target().world();
    BlockRef targetBlock = world.blockAt(binding.target());
    List<ArchitectRedstonePulse.Snapshot> toggles = binding.toggle()
        ? plan(targetBlock, binding.face(), ArchitectWirelessRedstone::toggledCopy) : List.of();
    if (!toggles.isEmpty()) {
      if (authorizeSnapshots(player, world, toggles)) {
        applySnapshots(world, toggles, true);
        acceptPulse(player, binding.target());
      } else {
        rejectPulse(player);
      }
      return;
    }

    RedstonePort redstone = RedstonePort.current();
    if (redstone.available()) {
      BlockRef source = feedsThroughFace(targetBlock.state()) ? targetBlock.relative(binding.face()) : targetBlock;
      if (!authorizeBlock(player, targetBlock)) {
        rejectPulse(player);
        return;
      }
      if (redstone.pulse(source, MAX_POWER, ArchitectRedstonePulse.PULSE_TICKS)) {
        acceptPulse(player, binding.target());
        return;
      }
    }

    List<ArchitectRedstonePulse.Snapshot> snapshots = plan(targetBlock, binding.face(),
        (BlockStateRef state) -> poweredCopy(state, true));
    if (snapshots.isEmpty()) {
      rejectPulse(player);
      return;
    }
    if (!authorizeSnapshots(player, world, snapshots)) {
      rejectPulse(player);
      return;
    }

    ArchitectRedstonePulse.Activation activation = pulses.begin(binding.emitter(), snapshots);
    if (activation == null) {
      rejectPulse(player);
      return;
    }

    if (activation.firstPulse()) {
      try {
        applySnapshots(world, activation.snapshots(), true);
      } catch (RuntimeException | Error error) {
        rejectPulse(player);
        pulses.complete(activation);
        applySnapshots(world, activation.snapshots(), false);
        IllegalStateException failure = new IllegalStateException(
            "Failed to energize the Architect Redstone Remote block at " + binding.emitter(), error);
        AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
        throw failure;
      }
    }

    acceptPulse(player, binding.target());
    if (!AdaptApi.scheduler().runAt(binding.target(), () -> finishPulse(activation), ArchitectRedstonePulse.PULSE_TICKS)) {
      finishPulse(activation);
      AdaptApi.log().error("ArchitectWirelessRedstone failed", new IllegalStateException("Failed to schedule Architect Redstone Remote cleanup at "
          + binding.emitter()));
    }
  }

  private boolean authorizeSnapshots(PlayerRef player, WorldRef world,
                                     List<ArchitectRedstonePulse.Snapshot> snapshots) {
    for (ArchitectRedstonePulse.Snapshot snapshot : snapshots) {
      if (!authorizeBlock(player, world.blockAt(snapshot.x(), snapshot.y(), snapshot.z()))) {
        return false;
      }
    }
    return true;
  }

  private boolean authorizeBlock(PlayerRef player, BlockRef block) {
    Loc location = block.location();
    return canInteract(player, location) && canBlockPlace(player, location)
        && ProtectionProbes.attemptBlockUse(player, block);
  }

  /** The bound block's change, or failing that the changes of the components touching it. */
  private List<ArchitectRedstonePulse.Snapshot> plan(BlockRef block, BlockFace face, UnaryOperator<BlockStateRef> change) {
    List<ArchitectRedstonePulse.Snapshot> snapshots = new ArrayList<>();
    addSnapshots(block, snapshots, change);
    if (!snapshots.isEmpty()) {
      return snapshots;
    }

    if (ArchitectRedstonePulse.isBindableFace(face)) {
      addSnapshots(block.relative(face), snapshots, change);
    }
    for (BlockFace neighbourFace : PULSE_NEIGHBOURS) {
      addSnapshots(block.relative(neighbourFace), snapshots, change);
    }

    return snapshots;
  }

  private void addSnapshots(BlockRef block, List<ArchitectRedstonePulse.Snapshot> out, UnaryOperator<BlockStateRef> change) {
    ArchitectRedstonePulse.Snapshot snapshot = snapshot(block, out, change);
    if (snapshot == null) {
      return;
    }

    out.add(snapshot);
    BlockFace otherHalfFace = doorOtherHalf(block.state());
    if (otherHalfFace == null) {
      return;
    }

    ArchitectRedstonePulse.Snapshot half = snapshot(block.relative(otherHalfFace), out, change);
    if (half != null) {
      out.add(half);
    }
  }

  /** Doors are the two-block halves with a hinge: the other half sits above the lower one and below the upper one. */
  static BlockFace doorOtherHalf(BlockStateRef state) {
    String half = state.property("half");
    if (half == null || state.property("hinge") == null) {
      return null;
    }
    return "lower".equals(half) ? BlockFace.UP : BlockFace.DOWN;
  }

  private ArchitectRedstonePulse.Snapshot snapshot(BlockRef block,
                                                   List<ArchitectRedstonePulse.Snapshot> taken,
                                                   UnaryOperator<BlockStateRef> change) {
    for (ArchitectRedstonePulse.Snapshot existing : taken) {
      if (existing.x() == block.x() && existing.y() == block.y()
          && existing.z() == block.z()) {
        return null;
      }
    }

    BlockStateRef original = block.state();
    BlockStateRef powered = change.apply(original);
    if (powered == null || matches(powered, original)) {
      return null;
    }

    return new ArchitectRedstonePulse.Snapshot(
        block.x(), block.y(), block.z(), original, powered);
  }

  private static boolean matches(BlockStateRef first, BlockStateRef second) {
    return first.type().equals(second.type()) && first.properties().equals(second.properties());
  }

  private void applySnapshots(WorldRef world, List<ArchitectRedstonePulse.Snapshot> snapshots,
                              boolean powered) {
    for (ArchitectRedstonePulse.Snapshot snapshot : snapshots) {
      BlockRef block = world.blockAt(snapshot.x(), snapshot.y(), snapshot.z());
      BlockStateRef target = powered ? snapshot.powered() : snapshot.original();
      BlockStateRef expected = powered ? snapshot.original() : snapshot.powered();
      if (!matches(block.state(), expected)) {
        continue;
      }

      block.setState(target, true);
      if (powered && NOTE_BLOCK.equals(target.type())) {
        playNote(world, block, target);
      }
    }
  }

  /** Plays the note block's instrument at the block corner in the records category at volume 3. */
  private static void playNote(WorldRef world, BlockRef block, BlockStateRef note) {
    Id sound = noteSound(note.property("instrument"));
    if (sound == null) {
      return;
    }
    AdaptApi.platform().fx().sound(world, block.x(), block.y(), block.z(), sound, SoundCategory.RECORDS, 3.0F,
        notePitch(note.property("note")));
  }

  /** The instrument's sound event, or null for player heads, whose sound comes from the head itself. */
  static Id noteSound(String instrument) {
    if (instrument == null || instrument.equals("custom_head")) {
      return null;
    }
    return switch (instrument) {
      case "zombie", "skeleton", "creeper", "wither_skeleton", "piglin" ->
          Id.minecraft("block.note_block.imitate." + instrument);
      case "dragon" -> Id.minecraft("block.note_block.imitate.ender_dragon");
      default -> Id.minecraft("block.note_block." + instrument);
    };
  }

  static float notePitch(String note) {
    int value;
    try {
      value = note == null ? 0 : Integer.parseInt(note);
    } catch (NumberFormatException invalid) {
      value = 0;
    }
    return (float) Math.pow(2.0D, (value - 12.0D) / 12.0D);
  }

  /**
   * Returns a copy of the block state flipped to the requested power state, or
   * null when the block has no redstone state that can be driven directly.
   */
  static BlockStateRef poweredCopy(BlockStateRef data, boolean powered) {
    if (data == null || !isDriveable(data)) {
      return null;
    }

    if (data.property(LIT) != null) {
      return data.with(LIT, Boolean.toString(powered));
    }

    if (data.property(POWER) != null) {
      return data.with(POWER, Integer.toString(powered ? MAX_POWER : 0));
    }

    if (data.property(OPEN) != null) {
      return data.with(OPEN, Boolean.toString(powered));
    }

    if (data.property(POWERED) != null) {
      return data.with(POWERED, Boolean.toString(powered));
    }

    return null;
  }

  /**
   * The state a remote leaves a lamp, copper bulb, door, trapdoor or fence gate in: lit or open flipped and kept, as a
   * lever would hold it. Null for anything else, which a remote pulses instead.
   */
  static @Nullable BlockStateRef toggledCopy(@Nullable BlockStateRef data) {
    if (data == null) {
      return null;
    }
    String path = data.type().path();
    String lit = data.property(LIT);
    if (lit != null && (REDSTONE_LAMP.equals(data.type()) || path.endsWith("copper_bulb"))) {
      return data.with(LIT, Boolean.toString(!Boolean.parseBoolean(lit)));
    }
    String open = data.property(OPEN);
    if (open != null && (path.endsWith("_door") || path.endsWith("_trapdoor") || path.endsWith("_fence_gate"))) {
      return data.with(OPEN, Boolean.toString(!Boolean.parseBoolean(open)));
    }
    return null;
  }

  static boolean isDriveable(BlockStateRef data) {
    if (data == null) {
      return false;
    }

    if (data.property(LIT) != null) {
      return isRedstoneLightable(data.type());
    }

    return data.property(POWER) != null || data.property(POWERED) != null;
  }

  /**
   * A real signal powers what touches its source, never the source itself, so the bound block is fed from the cell on
   * its bound face, as a redstone block placed there would: a lamp, bulb, door or wire reacts, and a solid block passes
   * the power on to what touches it. A bound lever, button, plate or other signal source sends it from where it stands.
   */
  static boolean feedsThroughFace(BlockStateRef state) {
    return state != null && !isSignalSource(state.type());
  }

  private static boolean isSignalSource(Id type) {
    String path = type.path();
    return path.equals("lever") || path.endsWith("_button") || path.endsWith("pressure_plate")
        || path.equals("tripwire_hook") || path.equals("observer") || path.equals("target")
        || path.startsWith("daylight_detector") || path.equals("lightning_rod") || path.endsWith("sculk_sensor")
        || (path.startsWith("redstone_") && path.endsWith("torch"));
  }

  /**
   * Lightable also covers furnaces, campfires, and candles. Only redstone
   * fixtures may be lit by a pulse.
   */
  static boolean isRedstoneLightable(Id material) {
    return Id.minecraft("redstone_lamp").equals(material)
        || REDSTONE_TORCH.equals(material)
        || Id.minecraft("redstone_wall_torch").equals(material);
  }

  private void finishPulse(ArchitectRedstonePulse.Activation activation) {
    if (!pulses.complete(activation)) {
      return;
    }

    WorldRef world = AdaptApi.platform().host().world(activation.emitter().worldId());
    if (world == null || !world.isChunkLoaded(
        activation.emitter().x() >> 4, activation.emitter().z() >> 4)) {
      return;
    }
    restoreEmitter(world, new ArchitectRedstonePulse.Restoration(
        activation.emitter(), activation.snapshots()));
  }

  private void showPulseSuccess(PlayerRef player, Loc target) {
    Loc targetCenter = target.add(0.5D, 0.5D, 0.5D);
    ArcOrigin origin = arcOrigins.get(player.uuid());
    Vec3 from = origin != null && origin.untilMillis() >= System.currentTimeMillis() ? origin.from()
        : player.eyeLocation().position();
    FxCue arc = new FxCue(ArchitectDeclarations.Cues.SIGNAL_ARC, towards(targetCenter.position(), from).build());
    AdaptApi.scheduler().runAt(targetCenter, () -> cue(targetCenter, arc, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          TradeLooks.frameRig(this, targetCenter, Vec3.UP, TradeLooks.Frame.BLUEPRINT, 0.75D, 0.5D, 0D, 10, SIGNAL_RED,
              FxKind.AESTHETIC, player);
          fallback.sound(Sounds.BLOCK_BEACON_POWER_SELECT, 0.3F, 1.4F);
        }));
    AdaptApi.scheduler().runEntity(player, () -> {
      cue(player.eyeLocation(), FxCue.of(ArchitectDeclarations.Cues.REMOTE_SPARK), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .burst(Particles.ELECTRIC_SPARK, 4, 0.15D)
          .sound(Sounds.BLOCK_NOTE_BLOCK_PLING, 0.5F, 2.0F));
      addStat(player, "architect.wireless-redstone.pulses", 1);
    });
  }

  private void showPulseFailure(PlayerRef player) {
    AdaptApi.scheduler().runEntity(player, () -> cue(player.eyeLocation(), new FxCue(ArchitectDeclarations.Cues.REMOTE_FIZZLE,
            FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
            .burst(Particles.SMOKE, 1, 0.05D)
            .sound(Sounds.BLOCK_REDSTONE_TORCH_BURNOUT, 0.1F, 0.9F)));
  }

  private void acceptPulse(PlayerRef player, Loc target) {
    UUID playerId = player.uuid();
    if (AdaptApi.scheduler().runEntity(player, () -> {
      pendingPulsePlayers.remove(playerId);
      if (!player.isOnline()) {
        return;
      }
      pulseCd.mark(player, getConfig().cooldown);
      showPulseSuccess(player, target);
    })) {
      return;
    }

    pendingPulsePlayers.remove(playerId);
    AdaptApi.log().error("ArchitectWirelessRedstone failed", new IllegalStateException("Failed to schedule Architect Redstone Remote success for "
        + playerId));
  }

  private void rejectPulse(PlayerRef player) {
    pendingPulsePlayers.remove(player.uuid());
    showPulseFailure(player);
  }

  private boolean restoreEmitter(WorldRef world, ArchitectRedstonePulse.Restoration restoration) {
    try {
      applySnapshots(world, restoration.snapshots(), false);
      return true;
    } catch (RuntimeException | Error error) {
      AdaptApi.log().error("Failed to restore an Architect Redstone Remote block at "
          + restoration.emitter(), null);
      AdaptApi.log().error("ArchitectWirelessRedstone failed", error);
      return false;
    }
  }

  private static boolean worldBlacklisted(WorldRef world) {
    return world != null && AdaptApi.settings().isWorldBlacklisted(world.key());
  }

  private boolean isValidHeight(WorldRef world, int y) {
    return y >= world.minHeight() && y < world.maxHeight();
  }

  private boolean claimEmitterForCurrentRuntime(ArchitectRedstonePulse.Emitter emitter) {
    Long owner = SHUTDOWN_RESTORATION_OWNERS.compute(emitter, (key, currentOwner) ->
        currentOwner != null && currentOwner >= runtimeGeneration ? currentOwner : null);
    return owner == null;
  }

  private ShutdownRestorationTask registerShutdownRestoration(
      ArchitectRedstonePulse.Restoration restoration) {
    ArchitectRedstonePulse.Emitter emitter = restoration.emitter();
    ShutdownRestorationTask task = new ShutdownRestorationTask(
        restoration, runtimeGeneration, new CompletableFuture<>());
    SHUTDOWN_RESTORATION_OWNERS.merge(emitter, runtimeGeneration, Long::max);
    return task;
  }

  private void releaseShutdownRestoration(ArchitectRedstonePulse.Emitter emitter,
                                          long ownerGeneration) {
    SHUTDOWN_RESTORATION_OWNERS.remove(emitter, ownerGeneration);
  }

  private boolean isRestorationThreadOwned(Loc location) {
    return AdaptApi.scheduler().isRegionized()
        ? AdaptApi.scheduler().owns(location)
        : AdaptApi.scheduler().isTickThread();
  }

  private void completeShutdownRestoration(ShutdownRestorationTask task) {
    releaseShutdownRestoration(task.restoration().emitter(), task.ownerGeneration());
    task.completion().complete(null);
  }

  private boolean failShutdownRestoration(ShutdownRestorationTask task, IllegalStateException failure) {
    releaseShutdownRestoration(task.restoration().emitter(), task.ownerGeneration());
    return task.completion().completeExceptionally(failure);
  }

  private void restoreShutdownEmitter(WorldRef world, ShutdownRestorationTask task) {
    ArchitectRedstonePulse.Restoration restoration = task.restoration();
    ArchitectRedstonePulse.Emitter emitter = restoration.emitter();
    long ownerGeneration = task.ownerGeneration();
    Long currentOwner = SHUTDOWN_RESTORATION_OWNERS.get(emitter);
    if (currentOwner == null || currentOwner != ownerGeneration) {
      completeShutdownRestoration(task);
      return;
    }
    if (pulses.owns(emitter)) {
      completeShutdownRestoration(task);
      return;
    }
    if (!SHUTDOWN_RESTORATION_OWNERS.remove(emitter, ownerGeneration)) {
      completeShutdownRestoration(task);
      return;
    }
    if (restoreEmitter(world, restoration)) {
      completeShutdownRestoration(task);
      return;
    }
    failShutdownRestoration(task, new IllegalStateException(
        "Architect Redstone Remote could not restore emitter " + emitter));
  }

  private void scheduleRestoration(ShutdownRestorationTask task, int attempt) {
    if (task.completion().isDone()) {
      return;
    }

    ArchitectRedstonePulse.Restoration restoration = task.restoration();
    ArchitectRedstonePulse.Emitter emitter = restoration.emitter();
    WorldRef world = AdaptApi.platform().host().world(emitter.worldId());
    if (world == null) {
      failShutdownRestoration(task, new IllegalStateException(
          "Architect Redstone Remote bound world is unavailable for " + emitter));
      return;
    }

    Loc location = new Loc(world, emitter.x(), emitter.y(), emitter.z());
    if (isRestorationThreadOwned(location)) {
      if (world.isChunkLoaded(emitter.x() >> 4, emitter.z() >> 4)) {
        restoreShutdownEmitter(world, task);
      } else {
        failShutdownRestoration(task, new IllegalStateException(
            "Architect Redstone Remote bound chunk is not loaded for " + emitter));
      }
      return;
    }
    if (!AdaptApi.isRunning() || AdaptApi.isStopping()) {
      failShutdownRestoration(task, new IllegalStateException(
          "Adapt disabled before a region-safe Architect Redstone Remote restoration for "
              + emitter));
      return;
    }
    boolean scheduled = AdaptApi.scheduler().runAt(location, () -> {
      if (world.isChunkLoaded(emitter.x() >> 4, emitter.z() >> 4)) {
        restoreShutdownEmitter(world, task);
      } else {
        failShutdownRestoration(task, new IllegalStateException(
            "Architect Redstone Remote bound chunk is not loaded for " + emitter));
      }
    });
    if (scheduled) {
      return;
    }
    if (attempt < MAX_SCHEDULE_ATTEMPTS) {
      CompletableFuture.delayedExecutor(50L, TimeUnit.MILLISECONDS)
          .execute(() -> scheduleRestoration(task, attempt + 1));
      return;
    }

    failShutdownRestoration(task, new IllegalStateException(
        "Failed to schedule a region-safe Architect Redstone Remote restoration at " + emitter
            + " after " + MAX_SCHEDULE_ATTEMPTS + " attempts"));
  }

  private void awaitShutdownRestorations(List<ShutdownRestorationTask> tasks, long deadlineNanos) {
    for (int index = 0; index < tasks.size(); index++) {
      ShutdownRestorationTask task = tasks.get(index);
      long remainingNanos = deadlineNanos - System.nanoTime();
      if (remainingNanos <= 0L) {
        timeoutShutdownRestorations(tasks, index);
        return;
      }

      try {
        task.completion().get(remainingNanos, TimeUnit.NANOSECONDS);
      } catch (ExecutionException exception) {
        logShutdownRestorationFailure(task, exception.getCause());
      } catch (TimeoutException exception) {
        timeoutShutdownRestorations(tasks, index);
        return;
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
        interruptShutdownRestorations(tasks, index, exception);
        return;
      }
    }
  }

  private void timeoutShutdownRestorations(List<ShutdownRestorationTask> tasks, int startIndex) {
    for (int index = startIndex; index < tasks.size(); index++) {
      ShutdownRestorationTask task = tasks.get(index);
      if (task.completion().isDone()) {
        reportCompletedShutdownRestoration(task);
        continue;
      }
      IllegalStateException failure = new IllegalStateException(
          "Timed out after " + SHUTDOWN_RESTORATION_TIMEOUT_MILLIS
              + "ms waiting for Architect Redstone Remote restoration at "
              + task.restoration().emitter());
      if (failShutdownRestoration(task, failure)) {
        logShutdownRestorationFailure(task, failure);
      } else {
        reportCompletedShutdownRestoration(task);
      }
    }
  }

  private void interruptShutdownRestorations(List<ShutdownRestorationTask> tasks, int startIndex,
                                             InterruptedException interruption) {
    for (int index = startIndex; index < tasks.size(); index++) {
      ShutdownRestorationTask task = tasks.get(index);
      if (task.completion().isDone()) {
        reportCompletedShutdownRestoration(task);
        continue;
      }
      IllegalStateException failure = new IllegalStateException(
          "Interrupted while waiting for Architect Redstone Remote restoration at "
              + task.restoration().emitter(), interruption);
      if (failShutdownRestoration(task, failure)) {
        logShutdownRestorationFailure(task, failure);
      } else {
        reportCompletedShutdownRestoration(task);
      }
    }
  }

  private void reportCompletedShutdownRestoration(ShutdownRestorationTask task) {
    try {
      task.completion().join();
    } catch (RuntimeException exception) {
      Throwable failure = exception.getCause() == null ? exception : exception.getCause();
      logShutdownRestorationFailure(task, failure);
    }
  }

  private void logShutdownRestorationFailure(ShutdownRestorationTask task, Throwable failure) {
    ArchitectRedstonePulse.Emitter emitter = task.restoration().emitter();
    String detail = failure == null ? "unknown failure" : failure.getMessage();
    AdaptApi.log().error("Architect Redstone Remote restoration failed at " + emitter + ": " + detail, null);
    if (failure != null) {
      AdaptApi.log().error("ArchitectWirelessRedstone failed", failure);
    }
  }

  @Override
  public void unregister() {
    super.unregister();
    pendingPulsePlayers.clear();
    long deadlineNanos = System.nanoTime()
        + TimeUnit.MILLISECONDS.toNanos(SHUTDOWN_RESTORATION_TIMEOUT_MILLIS);
    List<ShutdownRestorationTask> restorations = new ArrayList<>();
    for (ArchitectRedstonePulse.Restoration restoration : pulses.close()) {
      restorations.add(registerShutdownRestoration(restoration));
    }
    for (ShutdownRestorationTask restoration : restorations) {
      if (System.nanoTime() >= deadlineNanos) {
        timeoutShutdownRestorations(restorations, 0);
        return;
      }
      scheduleRestoration(restoration, 1);
    }
    awaitShutdownRestorations(restorations, deadlineNanos);
  }

  private record BindingRequest(Loc target, BlockFace face, int handSlot, ItemRef handSnapshot) {
  }

  private record PulseBinding(Loc target, BlockFace face,
                              ArchitectRedstonePulse.Emitter emitter, boolean toggle) {
  }

  private record ShutdownRestorationTask(ArchitectRedstonePulse.Restoration restoration,
                                         long ownerGeneration,
                                         CompletableFuture<Void> completion) {
  }

  @ConfigDescription("Use a crafted redstone remote to make a bound block emit redstone at a distance.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Cooldown for the Architect Wireless Redstone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public int cooldown = 125;

    public Config() {
      permanent = true;
      baseCost = 3;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 4;
    }
  }
}
