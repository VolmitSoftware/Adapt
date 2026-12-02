package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeContainers;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The golems, Deposit Nodes and composters the Herbalism abilities Golemancy joins read. */
final class HerbalismG5Parts {
  static final Id COMPOSTER = Id.minecraft("composter");
  static final int FULL_COMPOSTER = 8;

  private HerbalismG5Parts() {
  }

  /** The player's working Harvester golems within {@code radius} of {@code center}, at most {@code most}. */
  static List<GolemHandle> harvesters(PlayerRef player, Loc center, double radius, int most) {
    List<GolemHandle> found = new ArrayList<>();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (found.size() >= most) {
        break;
      }
      GolemHandle golem = GolemancyRuntime.handle(entity).orElse(null);
      if (golem != null && player.uuid().equals(golem.owner()) && golem.core() == GolemCoreType.HARVESTER
          && !golem.isDormant() && !golem.isRetired()) {
        found.add(golem);
      }
    }
    return found;
  }

  /** The container of the owner's Deposit Node nearest {@code at} within {@code radius} that they may open, or null. */
  static @Nullable InventoryRef deposit(Adaptation<?> owner, PlayerRef player, Loc at, double radius) {
    BlockRef node = depositNode(owner, player, at, radius);
    return node == null ? null : NodeContainers.inventory(node).orElse(null);
  }

  /** The block of the owner's Deposit Node nearest {@code at} within {@code radius} that they may open, or null. */
  static @Nullable BlockRef depositNode(Adaptation<?> owner, PlayerRef player, Loc at, double radius) {
    NodeService service = GolemancyRuntime.nodes().orElse(null);
    if (service == null) {
      return null;
    }
    WorldRef world = at.world();
    BlockRef nearest = null;
    double best = Double.MAX_VALUE;
    for (NodeIndex.Entry entry : service.index().near(world.uid(), at.x(), at.y(), at.z(), radius)) {
      NodeKey key = entry.key();
      if (entry.record().type() != NodeType.DEPOSIT || !player.uuid().equals(entry.record().owner())) {
        continue;
      }
      BlockRef block = world.blockAt(key.x(), key.y(), key.z());
      if (!AdaptApi.scheduler().owns(block.location()) || !owner.canAccessChest(player, block.location())) {
        continue;
      }
      double distance = key.distanceSquared(at.x(), at.y(), at.z());
      if (distance < best && NodeContainers.inventory(block).isPresent()) {
        nearest = block;
        best = distance;
      }
    }
    return nearest;
  }

  /**
   * The composter this click runs a Compost Cascade on, or null. Read it before the cascade's own monitor handler, at a
   * priority under {@code MONITOR}.
   */
  static @Nullable BlockRef cascadeTarget(PlayerInteractEvent e) {
    BlockRef composter = e.clickedBlock();
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.useBlock() == UseResult.DENY
        || composter == null || !COMPOSTER.equals(composter.type()) || !player.isSneaking()
        || player.hasCooldown(COMPOSTER) || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0
        || !BindingRoute.vanilla(player, HerbalismDeclarations.COMPOST_CASCADE)) {
      return null;
    }
    return composter;
  }

  /** The composter a press of the Compost Cascade binding runs a cascade on, or null. */
  static @Nullable BlockRef pressTarget(PlayerRef player) {
    BlockRef composter = HerbalismCompostCascade.aimedComposter(player);
    return composter == null || player.hasCooldown(COMPOSTER)
        || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0 ? null : composter;
  }

  /** Raises the composter by {@code levels}, at most to full; the levels that did not fit. */
  static int fill(BlockRef composter, int levels) {
    String property = composter.state().property("level");
    int now = property == null ? -1 : Integer.parseInt(property);
    if (now < 0 || levels <= 0) {
      return Math.max(0, levels);
    }
    int raised = Math.min(FULL_COMPOSTER, now + levels);
    composter.setState(composter.state().with("level", Integer.toString(raised)), true);
    return levels - (raised - now);
  }
}
