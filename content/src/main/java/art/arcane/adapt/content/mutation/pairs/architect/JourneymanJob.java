package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.adaptation.golemancy.InputNodeBehavior;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCargo;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.node.NodeContainers;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One Journeyman Golem job: a golem lays the cells of a chalk fill or a template stamp, one real placement at a time,
 * each paid with one item from its linked chest and then its own cargo. It works only while its owner is in range.
 */
final class JourneymanJob {
  private final JourneymanGolem ability;
  private final UUID owner;
  private final GolemHandle golem;
  private final JourneymanPlan plan;
  private int next;
  private int placed;
  private int refused;
  private int unreachable;
  private int age;
  private double budget;
  private boolean ended;
  private boolean away;
  private @Nullable TaskHandle task;

  JourneymanJob(JourneymanGolem ability, UUID owner, GolemHandle golem, JourneymanPlan plan) {
    this.ability = ability;
    this.owner = owner;
    this.golem = golem;
    this.plan = plan;
  }

  GolemHandle golem() {
    return golem;
  }

  UUID owner() {
    return owner;
  }

  JourneymanPlan plan() {
    return plan;
  }

  int next() {
    return next;
  }

  int placed() {
    return placed;
  }

  void restore(int savedNext, int savedPlaced) {
    next = Math.max(0, Math.min(plan.size(), savedNext));
    placed = Math.max(0, savedPlaced);
  }

  /** Starts the work loop on the golem; nothing happens while it already runs. */
  void resume() {
    MobRef body = golem.entity();
    if (ended || task != null || body == null || !body.isValid()) {
      return;
    }
    GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.holdNavigation(true));
    task = AdaptApi.scheduler().repeatEntity(body, this::tick, 1L, 1L, this::retired);
  }

  /** Stops the loop and keeps the job so it can resume. */
  void pause() {
    if (task != null) {
      task.cancel();
      task = null;
    }
    release();
    if (!ended) {
      ability.save(this);
    }
  }

  private void release() {
    MobRef body = golem.entity();
    if (body != null) {
      GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.holdNavigation(false));
    }
  }

  private void retired() {
    task = null;
    if (!awake()) {
      finish(null, null);
    } else {
      pause();
    }
  }

  private boolean awake() {
    MobRef body = golem.entity();
    return !golem.isRetired() && !golem.isDormant() && body != null && body.isValid();
  }

  private void tick() {
    if (ended) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (player == null || !player.isOnline()) {
      pause();
      return;
    }
    int level = ability.getActiveLevel(player);
    if (level <= 0 || !awake()) {
      finish(awake() ? player : null, null);
      return;
    }
    MobRef body = golem.entity();
    if (!inRange(player, body)) {
      if (!away) {
        away = true;
        HudStatus.show(player, Text.key(ability.lang("away")).resolve(player));
      }
      return;
    }
    away = false;
    age++;
    budget = Math.min(budget + ability.perSecond(level) / 20D, Math.max(1D, ability.getConfig().buildBlocksPerTick));
    while (budget >= 1D) {
      if (next >= plan.size() || placed >= ability.maxJob(level)) {
        finish(player, null);
        return;
      }
      BlockRef block = plan.block(next);
      if (block == null) {
        return;
      }
      if (!open(block)) {
        next++;
        continue;
      }
      double reach = ability.getConfig().cellReach;
      if (body.location().distanceSquared(block.center()) > reach * reach) {
        if (age % Math.max(1, ability.getConfig().repathTicks) == 0 && !GolemWorkMotion.walkTo(golem, block, reach - 0.5D)) {
          unreachable++;
          next++;
        }
        return;
      }
      if (!ability.canBlockPlace(player, block.location())) {
        refused++;
        next++;
        continue;
      }
      BlockStateRef state = plan.state(next);
      if (state.placementItem() == null) {
        refused++;
        next++;
        continue;
      }
      ItemRef paid = take(player, state.placementItem());
      if (paid == null) {
        finish(player, Stop.EMPTY);
        return;
      }
      if (!lay(player, block, state, paid)) {
        refused++;
        give(paid);
        next++;
        continue;
      }
      next++;
      placed++;
      budget -= 1D;
      if (placed % ability.getConfig().saveEvery == 0) {
        ability.save(this);
      }
    }
  }

  private boolean inRange(PlayerRef player, MobRef body) {
    double range = ability.getConfig().ownerRange;
    return player.location().sameWorld(body.location()) && player.location().distanceSquared(body.location()) <= range * range;
  }

  private static boolean open(BlockRef block) {
    WorldRef world = block.world();
    return block.y() >= world.minHeight() && block.y() < world.maxHeight()
        && world.isChunkLoaded(block.x() >> 4, block.z() >> 4) && (block.isAir() || block.isReplaceable());
  }

  private boolean lay(PlayerRef player, BlockRef block, BlockStateRef state, ItemRef paid) {
    if (!ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return false;
    }
    BlockStateRef replaced = block.state();
    block.setState(state, true);
    if (!block.type().equals(state.type())) {
      block.setState(replaced, false);
      return false;
    }
    XpProvenance.recordPlacement(block, player);
    MobRef body = golem.entity();
    body.lookAt(block.center());
    body.swingHand(Hand.MAIN_HAND);
    Id sound = ArchitectBuilds.setSound(state);
    Fx.cue(ability, block.center(), new FxCue(ArchitectDeclarations.Cues.JOURNEYMAN_GOLEM,
            FxArgs.builder().id("block", state.type()).id("sound", sound).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        fx -> fx.burst(Particles.blockCrack(state), 4, 0.3D).sound(sound, 0.7F, 0.9F));
    return true;
  }

  /** One item of {@code type} from the linked chest, then the golem's own cargo; null when neither has it. */
  private @Nullable ItemRef take(PlayerRef player, Id type) {
    BlockRef chest = InputNodeBehavior.linkedChest(golem);
    if (chest != null && ability.allowsChest(player, chest)) {
      Optional<InventoryRef> inventory = NodeContainers.inventory(chest);
      if (inventory.isPresent() && inventory.get().removeItem(type, 1) == 1) {
        return AdaptApi.platform().host().items().create(type);
      }
    }
    for (String encoded : List.copyOf(golem.state().carried())) {
      ItemRef stack;
      try {
        stack = GolemState.decodeItem(encoded);
      } catch (RuntimeException corrupt) {
        continue;
      }
      if (stack == null || !stack.type().equals(type) || !golem.removeCarried(encoded)) {
        continue;
      }
      if (stack.amount() > 1) {
        GolemCargo.deposit(golem, stack.copyWithAmount(stack.amount() - 1));
      }
      return stack.copyWithAmount(1);
    }
    return null;
  }

  private void give(ItemRef paid) {
    BlockRef chest = InputNodeBehavior.linkedChest(golem);
    Optional<InventoryRef> inventory = chest == null ? Optional.empty() : NodeContainers.inventory(chest);
    if (inventory.isPresent() && inventory.get().addItem(paid.copy()).isEmpty()) {
      return;
    }
    GolemCargo.deposit(golem, paid);
  }

  enum Stop {
    EMPTY
  }

  void finish(@Nullable PlayerRef player, @Nullable Stop stop) {
    if (ended) {
      return;
    }
    ended = true;
    if (task != null) {
      task.cancel();
      task = null;
    }
    release();
    ability.ended(this);
    if (player != null && player.isOnline()) {
      String key = stop == Stop.EMPTY ? "empty" : "done";
      String line = Text.key(ability.lang(key)).with("placed", Format.f(placed)).resolve(player);
      if (refused + unreachable > 0) {
        line += " " + Text.key(ability.lang("skipped")).with("count", Format.f(refused + unreachable)).resolve(player);
      }
      HudStatus.show(player, line);
    }
  }
}
