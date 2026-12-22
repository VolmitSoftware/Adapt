package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;


public class RangedArrowRecovery extends SimpleAdaptation<RangedArrowRecovery.Config> {
  public static final Id ID = Id.adapt("ranged/recovery");
  private static final DataKey<Byte> RECOVERY_KEY = DataKey.adapt("arrow-recovery", DataCodecs.BYTE);
  private static final byte ON_HIT = 1;
  private static final byte BLOCK_ONLY = 2;
  private static final Id INFINITY = Id.minecraft("infinity");
  private static final Map<Id, Function<ProjectileRef, @Nullable ItemRef>> CONTRIBUTIONS = new ConcurrentHashMap<>();

  public RangedArrowRecovery() {
    super(ID);
    registerConfiguration(RangedArrowRecovery.Config.class);
    setLocalizationKey("adapt.ranged.arrow_recovery");
    setIcon(Id.minecraft("arrow"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("arrow"))
        .key("challenge_ranged_arrow_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("spectral_arrow"))
            .key("challenge_ranged_arrow_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_ranged_arrow_500", "ranged.arrow-recovery.arrows-recovered", 500, 300);
    registerMilestone("challenge_ranged_arrow_10k", "ranged.arrow-recovery.arrows-recovered", 10000, 1000);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void onEntityShootBow(EntityShootBowEvent event) {
    if (!event.isCancelled() && event.consumeItem() && !RangedHeartseeker.isSeekingProjectile(event.projectile())
        && event.shooter() instanceof PlayerRef player && player.gameMode() != GameMode.CREATIVE
        && hasActiveAdaptation(player)
        && ShotFilter.launcher(getConfig().launchers, event.bow())
        && event.bow().enchantmentLevel(INFINITY) <= 0
        && event.projectile() instanceof ProjectileRef arrow
        && ShotFilter.projectile(getConfig().projectiles, arrow)
        && arrow.pickupRule() == ArrowPickup.ALLOWED && !RangedProjectiles.isCopy(arrow)) {
      // Roll once on the shooter's thread. A miss must leave the shot available to other
      // abilities even when the owner task would run after the arrow was destroyed.
      boolean returnOnHit = ThreadLocalRandom.current().nextDouble() < chancePerLevel(getActiveLevel(player));
      arrow.data().set(RECOVERY_KEY, returnOnHit ? ON_HIT : BLOCK_ONLY);
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void onProjectileHit(ProjectileHitEvent event) {
    ProjectileRef arrow = event.projectile();
    if (event.isCancelled() || RangedHeartseeker.isSeekingProjectile(arrow)
        || !RangedProjectiles.available(arrow) || !Byte.valueOf(ON_HIT).equals(arrow.data().get(RECOVERY_KEY))) {
      return;
    }
    if (event.hitEntity() == null || !(arrow.shooter() instanceof PlayerRef shooter)) {
      return;
    }
    arrow.data().remove(RECOVERY_KEY);
    ItemRef contributed = contributed(arrow);
    if (contributed != null && contributed.isEmpty()) {
      return;
    }
    ArrowPickup pickupStatus = arrow.pickupRule();
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    Loc impact = arrow.location();
    ItemRef carried = contributed == null ? arrow.item() : contributed;
    ItemRef snapshot = carried == null || carried.isEmpty() ? null : carried.copyWithAmount(1);
    if (!AdaptApi.scheduler().runEntity(shooter, () -> recoverArrow(shooter, arrow, impact, snapshot, pickupStatus),
        () -> AdaptApi.scheduler().runEntity(arrow, () -> restorePickup(arrow, pickupStatus)))) {
      arrow.setPickupRule(pickupStatus);
    }
  }

  /**
   * Masterwork: an arrow that sticks in a block near its shooter, and that the shooter could pick up, is taken out of
   * the world and handed back. Arrows farther away stay where they landed. Runs last so a bounce or another handler
   * that claimed the arrow keeps it.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void onArrowStuck(ProjectileHitEvent event) {
    ProjectileRef arrow = event.projectile();
    if (event.isCancelled()
        || event.hitEntity() != null
        || event.hitBlock() == null
        || !arrow.isValid()
        || RangedHeartseeker.isSeekingProjectile(arrow)
        || RangedProjectiles.TRIDENT.equals(arrow.type())
        || !isRecoverable(arrow)
        || arrow.pickupRule() != ArrowPickup.ALLOWED
        || !(arrow.shooter() instanceof PlayerRef shooter)
        || !masterworked(shooter)
        || !withinReturnRange(shooter, arrow.location())) {
      return;
    }
    ItemRef contributed = contributed(arrow);
    if (contributed != null && contributed.isEmpty()) {
      return;
    }
    ItemRef carried = contributed == null ? arrow.item() : contributed;
    ItemRef recovered = carried == null || carried.isEmpty()
        ? AdaptApi.platform().host().items().create(RangedProjectiles.ARROW, 1)
        : carried.copyWithAmount(1);
    Loc impact = arrow.location();
    arrow.data().remove(RECOVERY_KEY);
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    arrow.remove();
    Runnable dropAtImpact = () -> impact.world().dropItemNaturally(impact.position(), recovered);
    if (!AdaptApi.scheduler().runEntity(shooter, () -> returnStuckArrow(shooter, recovered, impact),
        () -> AdaptApi.scheduler().runAt(impact, dropAtImpact))) {
      dropAtImpact.run();
    }
  }

  private boolean withinReturnRange(PlayerRef shooter, Loc impact) {
    double range = getConfig().masterworkReturnRange;
    return impact.sameWorld(shooter.location())
        && impact.position().distanceSquared(shooter.location().position()) <= range * range;
  }

  private void returnStuckArrow(PlayerRef shooter, ItemRef recovered, Loc impact) {
    showReturn(shooter, recovered, impact);
    deliverRecoveredArrow(shooter, recovered);
  }

  /**
   * The recovered arrow flying back tip first along a shallow arc into the shooter's hand: drawn by the client where it
   * can, otherwise as a real arrow on a display that every viewer sees, with a puff where it came loose.
   */
  private void showReturn(PlayerRef shooter, ItemRef recovered, Loc impact) {
    if (RangedFidelity.flyTo(recovered, impact, shooter, RangedFidelity.ARROW_RETURN_FLIGHT)) {
      return;
    }
    FlyInRig.fly(this, recovered.copyWithAmount(1), impact, shooter, RangedFidelity.ARROW_RETURN_FLIGHT, shooter,
        (PlayerRef viewer) -> true);
    fx(impact, FxPriority.AMBIENT, FxKind.AESTHETIC, shooter).dustBurst(SkillMaterial.RANGED_LIGHT, 3, 0.2D, 0.9F);
  }

  private void recoverArrow(PlayerRef shooter, ProjectileRef arrow, Loc impact, ItemRef snapshot, ArrowPickup pickupStatus) {
    if (!shooter.isOnline() || getActiveLevel(shooter) <= 0) {
      AdaptApi.scheduler().runEntity(arrow, () -> restorePickup(arrow, pickupStatus));
      return;
    }

    ItemRef recovered = snapshot == null ? AdaptApi.platform().host().items().create(RangedProjectiles.ARROW, 1) : snapshot;
    showReturn(shooter, recovered, impact);
    deliverRecoveredArrow(shooter, recovered);
    addStat(shooter, "ranged.arrow-recovery.arrows-recovered", 1);
  }

  static void restorePickup(ProjectileRef arrow, ArrowPickup pickupStatus) {
    if (arrow.isValid() && arrow.pickupRule() == ArrowPickup.DISALLOWED) {
      arrow.setPickupRule(pickupStatus);
    }
  }

  static void deliverRecoveredArrow(PlayerRef shooter, ItemRef recoveredArrow) {
    List<ItemRef> leftovers = shooter.inventory().addItem(recoveredArrow);
    for (ItemRef leftover : leftovers) {
      shooter.world().dropItemNaturally(shooter.location().position(), leftover);
    }
  }

  /**
   * Lets {@code source} decide what Arrow Recovery hands back for its own arrows: {@code recovered} returns the item to
   * give, an empty stack to give nothing and leave the arrow alone, or null for an arrow that is not its own. Registering
   * the same source again replaces it.
   */
  public static void contributeRecovery(Id source, Function<ProjectileRef, @Nullable ItemRef> recovered) {
    CONTRIBUTIONS.put(source, recovered);
  }

  private static @Nullable ItemRef contributed(ProjectileRef arrow) {
    for (Function<ProjectileRef, @Nullable ItemRef> contribution : CONTRIBUTIONS.values()) {
      ItemRef recovered = contribution.apply(arrow);
      if (recovered != null) {
        return recovered;
      }
    }
    return null;
  }

  /** Reserve a paid shot for one return, excluding both ordinary pickup and Arrow Recovery. */
  public static boolean claim(ProjectileRef arrow) {
    if (!RangedProjectiles.available(arrow)) {
      return false;
    }
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    arrow.data().remove(RECOVERY_KEY);
    return true;
  }

  private boolean isRecoverable(ProjectileRef arrow) {
    Byte value = arrow.data().get(RECOVERY_KEY);
    return value != null && (value == ON_HIT || value == BLOCK_ONLY);
  }

  static double chanceFromTable(double[] chances, int level) {
    if (chances == null || chances.length == 0) {
      return 0;
    }
    int index = Math.max(0, Math.min(level, chances.length) - 1);
    return chances[index] / 100.0;
  }

  private double chancePerLevel(int level) {
    return chanceFromTable(getConfig().hitChance, level);
  }


  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.ranged.arrow_recovery.lore1").resolve());
    v.addLore(TextFormat.GREEN + Text.key("adapt.ranged.arrow_recovery.chance").withMarkup("chance", Format.pc(chancePerLevel(level), 0)).resolve());
  }

  @ConfigDescription("Chance to recover arrows after hitting or killing an enemy.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Hit Chance for the Ranged Arrow Recovery adaptation.", impact = "Add or remove entries to control which values are included.")
    double[] hitChance = {10, 20, 30, 40, 50, 60, 70, 80};
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(List.of("minecraft:arrow"));
    @ConfigDoc(value = "Masterwork: blocks from the shooter within which an arrow stuck in a block flies back.", impact = "Higher values return arrows from farther away.")
    double masterworkReturnRange = 8;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 8;
      initialCost = 1;
    }
  }
}
