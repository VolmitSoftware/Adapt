package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Small reads and hand-outs the Discovery abilities share: rewards, brushing, World Armor and the pulse target. */
public final class PairFinds {
  private static final Id SUSPICIOUS_SAND = Id.minecraft("suspicious_sand");
  private static final Id SUSPICIOUS_GRAVEL = Id.minecraft("suspicious_gravel");
  private static final Id COMPASS = Id.minecraft("compass");
  private static final int MAX_SEARCH_CHUNKS = 160;
  private static final List<Id> WORLD_ARMOR_OWNERS = List.of(DiscoveryArmor.ID, UnityPrime.ID);

  private PairFinds() {
  }

  /** Whether this is the sneaking right click with a compass in the main hand that sends a Cartographer Pulse. */
  public static boolean pulseClick(PlayerInteractEvent e) {
    InteractAction action = e.action();
    return e.hand() == Hand.MAIN_HAND && (action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK)
        && e.player().isSneaking() && COMPASS.equals(e.player().inventory().mainHand().type());
  }

  /** A new stack of {@code minecraft:<path>}. */
  public static ItemRef item(String path, int amount) {
    return AdaptApi.platform().host().items().create(Id.minecraft(path), amount);
  }

  /** Puts the stack in the player's inventory and drops what does not fit at their feet. */
  public static void give(PlayerRef player, ItemRef item) {
    give(player, item, player.eyeLocation().add(player.eyeLocation().direction().multiply(1.2D)));
  }

  /** As {@link #give(PlayerRef, ItemRef)}, with the stack flying in from {@code from} where clients draw it. */
  public static void give(PlayerRef player, ItemRef item, Loc from) {
    FlyInPort.current().fly(item.copy(), from, player, FlyInSpec.SINGLE);
    List<ItemRef> overflow = player.inventory().addItem(item);
    for (ItemRef left : overflow) {
      player.world().dropItemNaturally(player.location().position(), left);
    }
  }

  public static boolean suspicious(@Nullable Id type) {
    return SUSPICIOUS_SAND.equals(type) || SUSPICIOUS_GRAVEL.equals(type);
  }

  /** Whether this brush stroke finishes the suspicious block: it turns into plain sand or gravel. */
  public static boolean finishesBrush(BlockBrushEvent e) {
    return e.newState() != null && !suspicious(e.newState().type());
  }

  /** Archaeologist's rare reward chance at the player's level; {@code fallback} without Archaeologist. */
  public static double rareChance(PlayerRef player, double fallback) {
    DiscoveryArchaeologist archaeologist = PairAbility.owned(DiscoveryArchaeologist.ID, DiscoveryArchaeologist.class);
    int level = archaeologist == null ? 0 : archaeologist.getActiveLevel(player);
    return level <= 0 ? fallback : archaeologist.getRareRewardChance(level);
  }

  /** Whether the player's Field Notes bank pays its damage bonus: Field Notes, or Explorer's Luck standing in for it. */
  public static boolean notesActive(PlayerRef player) {
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    return (luck != null && luck.getActiveLevel(player) > 0) || (notes != null && notes.getActiveLevel(player) > 0);
  }

  /**
   * Credits the player with a kill of {@code species} as Field Notes counts one: Explorer's Luck when it stands in
   * for Field Notes, else Field Notes, banking the species and paying its first kill bounty.
   */
  public static void creditKill(PlayerRef killer, Id species, Loc where) {
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    if (luck != null && luck.getActiveLevel(killer) > 0) {
      luck.killOwned(killer, species);
      return;
    }
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    if (notes != null && notes.getActiveLevel(killer) > 0) {
      notes.recordKillOwned(killer, species, where);
    }
  }


  /** The face of the block at {@code center} that {@code eye} looks at: the unit axis it lies furthest along. */
  public static Vec3 face(Loc center, Loc eye) {
    double dx = eye.x() - center.x();
    double dy = eye.y() - center.y();
    double dz = eye.z() - center.z();
    double ax = Math.abs(dx);
    double ay = Math.abs(dy);
    double az = Math.abs(dz);
    if (ay >= ax && ay >= az) {
      return new Vec3(0D, Math.signum(dy) == 0D ? 1D : Math.signum(dy), 0D);
    }
    return ax >= az ? new Vec3(Math.signum(dx), 0D, 0D) : new Vec3(0D, 0D, Math.signum(dz));
  }

  /** The level direction from {@code center} toward {@code eye}; +z when straight above. */
  public static Vec3 toward(Loc center, Loc eye) {
    Vec3 flat = new Vec3(eye.x() - center.x(), 0D, eye.z() - center.z());
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }
  /**
   * The armor World Armor gives the player right now, applied by World Armor or by Unity Prime, which runs it in
   * World Armor's place while held; 0 without either.
   */
  public static double worldArmor(PlayerRef player) {
    double armor = 0D;
    for (Id owner : WORLD_ARMOR_OWNERS) {
      AttributeMod modifier = player.modifier(Attributes.ARMOR, AdaptAttributeService.get().modifierKey(owner.toString(), "armor"));
      armor += modifier == null ? 0D : Math.max(0D, modifier.amount());
    }
    return armor;
  }

  /**
   * The structure the player's Cartographer Pulse locks onto from where they stand, found again the pulse's way: its
   * structure preference and its search range at the player's pulse level. Null without the pulse or when none is in
   * range.
   */
  public static @Nullable Loc pulseTarget(PlayerRef player) {
    DiscoveryCartographerPulse pulse = PairAbility.owned(DiscoveryCartographerPulse.ID, DiscoveryCartographerPulse.class);
    int level = pulse == null ? 0 : pulse.getActiveLevel(player);
    if (level <= 0) {
      return null;
    }
    return pulse.locateNearestStructure(player, player.world(), player.location(), pulse.getSearchRange(level));
  }

  /** The nearest {@code type} structure within {@code rangeBlocks} of the player, or null. */
  public static @Nullable Loc locate(PlayerRef player, Id type, double rangeBlocks) {
    WorldRef world = player.world();
    int radiusChunks = Math.max(1, Math.min(MAX_SEARCH_CHUNKS, (int) Math.ceil(rangeBlocks / 16D)));
    try {
      return DiscoveryCartographerPulse.withinRange(player.location(), world.locateNearestStructure(player.location(), type,
          radiusChunks, false), rangeBlocks);
    } catch (RuntimeException e) {
      return null;
    }
  }
}
