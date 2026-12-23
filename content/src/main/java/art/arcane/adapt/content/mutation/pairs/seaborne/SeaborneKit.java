package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridents;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.IntPredicate;

/**
 * What the Seaborne abilities read from the adaptations they build on: parent levels on a mutated line, thrown
 * tridents, Hydro Jet bursts, Storm Strike's bolt and Tidal Ward's absorption.
 */
public final class SeaborneKit {
  public static final Id TRIDENT = SeaborneTridents.TRIDENT;
  /** Speed in blocks per tick a sneak while swimming must leave the player with to count as a jet. */
  public static final double JET_SPEED = 0.5D;
  private static final int MAX_AROUND = 32;
  /** How far above or below the player the feet of a creature are looked for whose body is still within reach. */
  private static final double TALLEST = 4D;

  private SeaborneKit() {
  }

  /**
   * The level {@code parent} works at for the player: its own or kept level, or the level a held upgrade it is a
   * source of lends it, even when the original is disabled in config. On a mutated line an upgrade's sources read 0 until the upgrade is learned: Hydro Jet, Trident
   * Mastery, Tidecaller and Storm Strike need Maelstrom; Organic Oxygen Tank, Dolphin's Grace, Tidal Ward, Brine Skin
   * and Rain-Fed need Leviathan; Fisher's Fantasy, Fish Whisperer and Deep Salvager need Deep Fortune.
   */
  public static int level(PlayerRef player, @Nullable Adaptation<?> parent) {
    return Mutations.workingLevel(parent, player);
  }

  /** {@link #level} of the registered adaptation {@code id}; 0 when it is missing. */
  public static int level(PlayerRef player, Id id) {
    return level(player, AdaptApi.content().adaptation(id).orElse(null));
  }

  /** Whether the player stands in water, swims, or has rain falling on them. */
  public static boolean wet(PlayerRef player) {
    return SeaborneWet.isWet(player);
  }

  /** The player who threw {@code entity} when it is a thrown trident, else null. */
  public static @Nullable PlayerRef thrower(@Nullable EntityRef entity) {
    return entity instanceof ProjectileRef trident && TRIDENT.equals(trident.type())
        && trident.shooter() instanceof PlayerRef player ? player : null;
  }

  /** The higher of the player's Hydro Jet and Maelstrom levels: what jets for them on a mutated line. */
  public static int jetLevel(PlayerRef player) {
    return Math.max(level(player, SeaborneHydroJet.ID), level(player, Maelstrom.ID));
  }

  /**
   * Whether this sneak, seen at MONITOR after Hydro Jet or Maelstrom ran, launched the player on a jet: they started
   * sneaking while swimming, can jet, and now move at jet speed.
   */
  public static boolean jetted(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    return !PredictedMotion.available() && e.isSneaking() && player.isSwimming() && player.velocity().lengthSquared() >= JET_SPEED * JET_SPEED
        && jetLevel(player) > 0;
  }

  /**
   * Runs {@code jet} for every jet a predicted client makes, with the player and the jet's heading, once per ability
   * class. Where movement is not predicted the sneak handlers see the jet through {@link #jetted} instead.
   */
  public static void onJet(PairAbility<?> ability, BiConsumer<PlayerRef, Vec3> jet) {
    SeaborneHydroJet.onJet(ability.getClass().getName(), jet);
  }

  /**
   * Spends {@code charges} jet charges, all or none: from Maelstrom's pool when the player holds it, else from the kept
   * Hydro Jet's. A predicted client sees the new count.
   */
  public static boolean spendJet(PlayerRef player, int charges) {
    if (charges <= 0) {
      return true;
    }
    Maelstrom maelstrom = Maelstrom.instance();
    if (maelstrom != null && maelstrom.getActiveLevel(player) > 0) {
      if (maelstrom.charges(player) < charges) {
        return false;
      }
      for (int i = 0; i < charges; i++) {
        maelstrom.spendCharge(player);
      }
      return true;
    }
    SeaborneHydroJet jet = PairAbility.owned(SeaborneHydroJet.ID, SeaborneHydroJet.class);
    if (jet == null || jet.charges(player) < charges) {
      return false;
    }
    for (int i = 0; i < charges; i++) {
      jet.spendCharge(player);
    }
    return true;
  }

  /**
   * Gives back up to {@code charges} jet charges to the pool {@link #spendJet} draws from, capped at its maximum; the
   * number given.
   */
  public static int refundJet(PlayerRef player, int charges) {
    if (charges <= 0) {
      return 0;
    }
    Maelstrom maelstrom = Maelstrom.instance();
    if (maelstrom != null && maelstrom.getActiveLevel(player) > 0) {
      return maelstrom.refundCharges(player, charges);
    }
    SeaborneHydroJet jet = PairAbility.owned(SeaborneHydroJet.ID, SeaborneHydroJet.class);
    return jet == null ? 0 : jet.refundCharges(player, charges);
  }

  /**
   * Runs {@code step} on the player's thread once a tick for up to {@code ticks} ticks after a jet, with the tick
   * number from 1, until it returns false or the player leaves.
   */
  public static void followJet(PlayerRef player, int ticks, IntPredicate step) {
    followJet(player, ticks, step, 1);
  }

  private static void followJet(PlayerRef player, int ticks, IntPredicate step, int tick) {
    if (tick > ticks) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead() && step.test(tick)) {
        followJet(player, ticks, step, tick + 1);
      }
    }, 1);
  }

  /** The registered Storm Strike, or null. */
  public static @Nullable SeaborneStormStrike storm() {
    return PairAbility.owned(SeaborneStormStrike.ID, SeaborneStormStrike.class);
  }

  /** The player's Storm Strike level; on a mutated line Maelstrom lends it. */
  public static int stormLevel(PlayerRef player) {
    return level(player, storm());
  }

  /** Storm Strike's bolt damage for the player, half again in a thunderstorm; 0 without Storm Strike. */
  public static double stormDamage(PlayerRef player) {
    SeaborneStormStrike storm = storm();
    int level = level(player, storm);
    return level <= 0 ? 0D : storm.getDamage(level, SeaborneWet.isInThunderstorm(player));
  }

  /**
   * Calls a Storm Strike bolt down on {@code target}: the lightning look at its feet and {@code damage} dealt as the
   * player's ability damage. The bolt starts no fire and converts nothing, as Storm Strike's own. False, striking
   * nothing, on the player, their pet, a minion, a farmed mob, a target protection or PvP rules refuse, or without
   * Storm Strike registered.
   */
  public static boolean bolt(PlayerRef player, LivingRef target, double damage) {
    SeaborneStormStrike storm = storm();
    if (storm == null || !strikeable(player, target) || Mutations.farmed(player, target)
        || !TargetRules.harmable(storm, player, target)) {
      return false;
    }
    target.world().strikeLightningEffect(target.location().position());
    if (damage > 0D) {
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    }
    return true;
  }

  /** Whether a Storm Strike style bolt may land on {@code target}: not one of the player's allies, or a minion. */
  public static boolean strikeable(PlayerRef player, @Nullable LivingRef target) {
    return target != null && !target.isDead() && !player.uuid().equals(target.tameOwner())
        && !TargetRules.isAlly(player, target) && !Minions.isMinion(target);
  }

  /** The registered Tidal Ward, or null. */
  public static @Nullable SeaborneTidalWard ward() {
    return PairAbility.owned(SeaborneTidalWard.ID, SeaborneTidalWard.class);
  }

  /** The player's Tidal Ward level; on a mutated line Leviathan lends it. */
  public static int wardLevel(PlayerRef player) {
    return level(player, ward());
  }

  /**
   * Adds {@code points} of absorption to the player's Tidal Ward, up to its cap, as being wet would; the points
   * actually added, 0 without Tidal Ward.
   */
  public static double addWard(PlayerRef player, double points) {
    SeaborneTidalWard tidal = ward();
    int level = level(player, tidal);
    if (level <= 0 || points <= 0D) {
      return 0D;
    }
    SeaborneTidalWard.Ward ward = tidal.wards.computeIfAbsent(player.uuid(), (UUID ignored) -> new SeaborneTidalWard.Ward());
    double before = Math.min(ward.points, Math.max(0D, player.absorption()));
    double next = Math.min(tidal.getCap(player.uuid(), level), before + points);
    if (next <= before) {
      return 0D;
    }
    ward.points = next;
    tidal.apply(player, ward, before);
    return next - before;
  }

  /** Shows a static layer on {@code entity} for {@code ticks}, 0 until hidden; nothing where layers are not drawn. */
  public static void layer(EntityRef entity, Id layer, int value, int ticks) {
    if (LayerPort.current().available()) {
      LayerPort.current().show(entity, LayerSpec.of(layer).value(value).forTicks(ticks));
    }
  }

  /** A shockwave ring with client knockback preview; false where the platform draws none. */
  public static boolean shock(Loc at, double radius, double strength, PlayerRef cause) {
    return ShockPort.current().available() && ShockPort.current().shock(at, new ShockSpec(radius, strength, 8, cause));
  }

  /** Puts {@code item} with the player, flying from {@code from} first where the client draws it. */
  public static void flyTo(PlayerRef player, ItemRef item, Loc from) {
    if (FlyInPort.current().available()) {
      FlyInPort.current().fly(item, from, player, FlyInSpec.SINGLE);
    }
  }

  /**
   * Draws {@code item} flying from {@code from} to the player on {@code spec}: the mod flight where clients draw it, and
   * the display rig for every viewer without the mod. The caller still moves the real item.
   */
  public static void fly(ContentComponent owner, PlayerRef player, ItemRef item, Loc from, FlyInSpec spec) {
    boolean drawn = FlyInPort.current().available() && FlyInPort.current().fly(item, from, player, spec);
    FlyInRig.fly(owner, item, from, player, spec, player, drawn ? DisplayRig::fallbackViewer : (PlayerRef viewer) -> true);
  }

  /** Flies {@code item} from {@code from} to the player on {@code spec}, then puts it in their inventory, dropping what does not fit. */
  public static void flyInto(ContentComponent owner, PlayerRef player, ItemRef item, Loc from, FlyInSpec spec) {
    fly(owner, player, item, from, spec);
    for (ItemRef left : player.inventory().addItem(item)) {
      giveCatch(player, left);
    }
  }

  /** The item a reeled-in catch brought up, or null when the event is no caught fish. */
  public static @Nullable ItemEntityRef caught(PlayerFishEvent e) {
    return e.state() == PlayerFishEvent.State.CAUGHT_FISH && e.caught() instanceof ItemEntityRef item && !item.isDead() ? item : null;
  }

  /** Drops a bonus catch at the angler's feet, as Fisher's Fantasy drops its own. */
  public static void giveCatch(PlayerRef player, ItemRef item) {
    player.world().dropItemNaturally(player.location().position(), item);
  }

  /** A new stack of {@code type}. */
  public static ItemRef item(Id type, int amount) {
    return AdaptApi.platform().host().items().create(type, amount);
  }

  /** The living creatures within {@code radius} of {@code center}, the player excluded, nearest first, at most 32. */
  public static List<LivingRef> around(PlayerRef player, Loc center, double radius) {
    Vec3 at = center.position();
    double reach = radius * radius;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : center.world().entitiesIn(Box.around(at, radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef living && !living.uuid().equals(player.uuid())
            && !living.isDead() && living.location().position().distanceSquared(at) <= reach)) {
      found.add((LivingRef) entity);
    }
    found.sort(Comparator.comparingDouble((LivingRef living) -> living.location().position().distanceSquared(at)));
    return found.size() > MAX_AROUND ? List.copyOf(found.subList(0, MAX_AROUND)) : found;
  }

  /**
   * The living creatures the player passes right now: those whose body comes within {@code reach} of the player's, so a
   * move just over a head or under a pair of feet counts as well. Nearest first, at most 32.
   */
  public static List<LivingRef> passed(PlayerRef player, double reach) {
    Vec3 feet = player.location().position();
    return around(player, player.location(), reach + TALLEST).stream()
        .filter((LivingRef living) -> {
          Vec3 at = living.location().position();
          double level = Math.max(at.y() - player.height(), Math.min(feet.y(), at.y() + living.height()));
          return feet.distanceSquared(at.withY(level)) <= reach * reach;
        }).toList();
  }
}
