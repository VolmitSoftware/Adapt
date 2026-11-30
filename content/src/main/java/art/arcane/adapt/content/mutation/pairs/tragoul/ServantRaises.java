package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spots the servants a sneak-right-click with a bone raised, whether Skeletal Servant or Deathless raised them: the
 * pack is read before the click is handled and again after it, and the servants that joined are the new ones.
 */
final class ServantRaises {
  private static final Id BONE = Id.minecraft("bone");

  private final Map<UUID, Snapshot> before = new ConcurrentHashMap<>();

  static @Nullable TragoulSkeletalServant pack() {
    TragoulSkeletalServant pack = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    return pack == null || !pack.isEnabled() ? null : pack;
  }

  /** Skeletal Servant's level for the player, at least 1 so a servant Deathless raised can rise again. */
  static int servantLevel(PlayerRef player) {
    TragoulSkeletalServant pack = pack();
    return pack == null ? 1
        : Math.max(1, Mutations.level(pack, (Adaptation<?> held) -> held.getActiveLevel(player)));
  }

  /** The servant's owner when it is a servant of {@code player}. */
  static boolean ownedBy(EntityRef entity, PlayerRef player) {
    return player.uuid().equals(TragoulSkeletalServant.getServantOwnerId(entity));
  }

  /** Whether the click is the gesture that raises a servant by hand. */
  static boolean raiseGesture(PlayerInteractEvent e) {
    return e.player().isSneaking() && e.hand() == Hand.MAIN_HAND && e.item() != null && BONE.equals(e.item().type())
        && (e.action() == InteractAction.RIGHT_CLICK_AIR || e.action() == InteractAction.RIGHT_CLICK_BLOCK);
  }

  void before(PlayerInteractEvent e) {
    TragoulSkeletalServant pack = pack();
    if (pack == null) {
      return;
    }
    Set<UUID> known = new HashSet<>();
    for (MobRef servant : pack.servants(e.player().uuid())) {
      known.add(servant.uuid());
    }
    before.put(e.player().uuid(), new Snapshot(e, known));
  }

  /** The servants this click raised. */
  List<MobRef> raised(PlayerInteractEvent e) {
    Snapshot snapshot = before.remove(e.player().uuid());
    TragoulSkeletalServant pack = pack();
    if (snapshot == null || snapshot.event().dispatchId() != e.dispatchId() || pack == null) {
      return List.of();
    }
    List<MobRef> raised = new ArrayList<>();
    for (MobRef servant : pack.servants(e.player().uuid())) {
      if (!snapshot.known().contains(servant.uuid()) && servant.isValid()) {
        raised.add(servant);
      }
    }
    return raised;
  }

  private record Snapshot(PlayerInteractEvent event, Set<UUID> known) {
  }
}
