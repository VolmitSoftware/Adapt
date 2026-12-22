package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordHits;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What the Swords abilities read from the adaptations they build on. On a mutated Swords line Bloody Blade reads
 * through Witherblade, Blade Flow and Crimson Cyclone through Tempest Flow, and Duelist's Focus and Executioner's
 * Edge through Duelist's Verdict; Machete, Riposte Window, Lunge Strike, Whetstone Ritual, Crescent Guard, Hamstring
 * and Heirloom Edge keep their own levels.
 */
public final class SwordsKit {
  /** Duelist's Verdict's duel radius. */
  public static final double DUEL_RADIUS = 7D;
  private static final Id WITHER = Id.minecraft("wither");

  private SwordsKit() {
  }

  /**
   * The level {@code parent} works at for the player: its own level, or the level a held upgrade it is a source of
   * lends it.
   */
  public static int level(PlayerRef player, @Nullable Adaptation<?> parent) {
    return Mutations.workingLevel(parent, player);
  }

  /** {@link #level} of the registered adaptation {@code id}; 0 when it is missing. */
  public static int level(PlayerRef player, Id id) {
    return level(player, AdaptApi.content().adaptation(id).orElse(null));
  }

  public static boolean isSword(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && ItemKinds.isSword(item);
  }

  /** The killer of {@code e} when they killed it by their own sword hit, else null. */
  public static @Nullable PlayerRef swordKiller(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.directDamager() == null || !killer.uuid().equals(e.directDamager().uuid())
        || !isSword(killer.inventory().mainHand())) {
      return null;
    }
    return killer;
  }

  public static @Nullable SwordsRiposteWindow riposteWindow() {
    return enabled(PairAbility.owned(SwordsRiposteWindow.ID, SwordsRiposteWindow.class));
  }

  /**
   * Whether the player's next sword hit spends an armed Riposte Window. Riposte Window spends it at HIGHEST priority,
   * so read this at HIGH or earlier.
   */
  public static boolean riposteArmed(PlayerRef player) {
    SwordsRiposteWindow riposte = riposteWindow();
    return riposte != null && riposte.getActiveLevel(player) > 0
        && riposte.riposteUntil.getOrDefault(player.uuid(), 0L) >= System.currentTimeMillis();
  }

  /** Arms the player's Riposte Window for {@code millis}, keeping a longer window already armed; false without it. */
  public static boolean armRiposte(PlayerRef player, long millis) {
    SwordsRiposteWindow riposte = riposteWindow();
    if (riposte == null || riposte.getActiveLevel(player) <= 0) {
      return false;
    }
    riposte.riposteUntil.merge(player.uuid(), System.currentTimeMillis() + millis, Math::max);
    return true;
  }

  public static @Nullable TempestFlow tempestFlow(PlayerRef player) {
    TempestFlow flow = enabled(PairAbility.owned(TempestFlow.ID, TempestFlow.class));
    return flow == null || flow.getActiveLevel(player) <= 0 ? null : flow;
  }

  /** Blade Flow stacks the player holds now through Tempest Flow; 0 without it. */
  public static int flowStacks(PlayerRef player) {
    TempestFlow flow = tempestFlow(player);
    return flow == null ? 0 : flow.flow.stacks(player.uuid(), System.currentTimeMillis());
  }

  /** The player's full flow stack count through Tempest Flow; 0 without it. */
  public static int flowCap(PlayerRef player) {
    TempestFlow flow = tempestFlow(player);
    return flow == null ? 0 : flow.getStackCap(flow.getActiveLevel(player));
  }

  /**
   * Whether a hit releases Crimson Cyclone's slash through Tempest Flow: a critical hit with the flow already full.
   * Tempest Flow builds the stack at HIGHEST priority, so read this at HIGH or earlier.
   */
  public static boolean cycloneSwing(PlayerRef player, boolean critical) {
    int cap = flowCap(player);
    return critical && cap > 0 && flowStacks(player) >= cap;
  }

  /** Crimson Cyclone's slash radius at the player's Tempest Flow level; 0 without it. */
  public static double cycloneRadius(PlayerRef player) {
    TempestFlow flow = tempestFlow(player);
    return flow == null ? 0D : flow.getSlashRadius(flow.getActiveLevel(player));
  }

  public static @Nullable DuelistsVerdict verdict() {
    return enabled(PairAbility.owned(DuelistsVerdict.ID, DuelistsVerdict.class));
  }

  /** Whether Duelist's Focus holds for the player: they have it and exactly one monster or player is near. */
  public static boolean inDuel(PlayerRef player) {
    return level(player, SwordsDuelistsFocus.ID) > 0 && SwordDuels.countEngaged(player, DUEL_RADIUS) == 1;
  }

  /** Whether the player's Executioner's Edge takes {@code target} as a finishing target at its health now. */
  public static boolean finishing(PlayerRef player, LivingRef target) {
    DuelistsVerdict verdict = verdict();
    return verdict != null && level(player, SwordsExecutionersEdge.ID) > 0 && verdict.finishing(target);
  }

  /** The player's Bloody Blade level, lent by Witherblade on a mutated line. */
  public static int bleedLevel(PlayerRef player) {
    return level(player, SwordsBloodyBlade.ID);
  }

  /** Whether {@code target} carries the Wither that Witherblade lays with its bleed. */
  public static boolean bleeding(LivingRef target) {
    return target.hasEffect(WITHER);
  }

  /**
   * Runs the sword on-hit adaptations (Witherblade, Poisoned Blade, Bloody Blade, Fire Aspect, and for a melee-range hit
   * Hamstring and the whetstone grinds) on {@code target} for a hit that was not a sword swing; {@code ranged} leaves
   * out the ones that need a blade's contact. A hit that dealt no damage lays nothing.
   */
  public static void applyOnHit(PlayerRef attacker, LivingRef target, ItemRef sword, double damage, boolean ranged) {
    if (damage > 0D) {
      SwordHits.applyOnHit(attacker, target, sword, ranged);
    }
  }

  /** Whether {@code target} still bleeds from a Witherblade bleed or a Serrated grind {@code player} started. */
  public static boolean bleedingFrom(LivingRef target, PlayerRef player) {
    Witherblade witherblade = enabled(PairAbility.owned(Witherblade.ID, Witherblade.class));
    if (witherblade != null && witherblade.bleedingFrom(target, player)) {
      return true;
    }
    TempestFlow flow = enabled(PairAbility.owned(TempestFlow.ID, TempestFlow.class));
    return flow != null && flow.serratedFrom(target, player);
  }

  /** Whether a sword hit by the player now is a Lunge Strike: they have it and are sprinting. */
  public static boolean lunging(PlayerRef player) {
    return player.isSprinting() && level(player, SwordsLungeStrike.ID) > 0;
  }

  public static @Nullable SwordsMachete machete() {
    return enabled(PairAbility.owned(SwordsMachete.ID, SwordsMachete.class));
  }

  /**
   * The Machete swing {@code e} makes, or null: a main-hand left click with a sword off cooldown by a player with
   * Machete. Machete puts the sword on cooldown when it cuts, so read this at LOW priority or earlier.
   */
  public static @Nullable MacheteSwing macheteSwing(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if ((action != InteractAction.LEFT_CLICK_AIR && action != InteractAction.LEFT_CLICK_BLOCK) || e.hand() != Hand.MAIN_HAND) {
      return null;
    }
    PlayerRef player = e.player();
    ItemRef sword = e.item();
    SwordsMachete machete = machete();
    if (machete == null || !isSword(sword) || player.hasCooldown(sword.type())) {
      return null;
    }
    int level = level(player, machete);
    if (level <= 0) {
      return null;
    }
    Loc center = player.eyeLocation().add(player.location().direction().multiply(2.25D)).add(0, -0.5D, 0);
    return new MacheteSwing(player, sword, level, center, machete.getRadius(level));
  }

  /** One Machete swing: its sphere center and radius at the player's Machete level. */
  public record MacheteSwing(PlayerRef player, ItemRef sword, int level, Loc center, double radius) {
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
    return found.size() > 32 ? List.copyOf(found.subList(0, 32)) : found;
  }

  /** The player's living tamed pets within {@code radius} of {@code center}, nearest first, at most 16. */
  public static List<LivingRef> pets(PlayerRef player, Loc center, double radius) {
    List<LivingRef> pets = new ArrayList<>();
    for (LivingRef living : around(player, center, radius)) {
      if (player.uuid().equals(living.tameOwner())) {
        pets.add(living);
      }
    }
    return pets.size() > 16 ? List.copyOf(pets.subList(0, 16)) : pets;
  }

  private static <T extends Adaptation<?>> @Nullable T enabled(@Nullable T adaptation) {
    return adaptation == null || !adaptation.isEnabled() ? null : adaptation;
  }
}
