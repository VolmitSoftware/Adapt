package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Enchanting, third ability: Projectile Protection on your leggings or boots makes Untouchable sidestep
 * more shots, and every shot sidestepped in that gear drops a little experience.
 */
public final class WardedReflexes extends PairAbility<WardedReflexes.Config> {
  private static final Id CUE_WARD = Id.adapt("agility/warded_reflexes");
  private static final Id LAYER_WARD = LayerLook.declare(Id.adapt("agility/ward_shimmer"), LayerLook.aura(0x3F5FE0));
  private static final Id PROJECTILE_PROTECTION = Id.minecraft("projectile_protection");
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();

  public WardedReflexes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chancePerLevelByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().xpByLevel, level)), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  /** Runs before Untouchable's HIGHEST sidestep, adding the ward's own chance. */
  @Handle(priority = EventPriority.HIGH)
  public void ward(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || !player.isSprinting() || AgilityMoves.level(AgilityMoves.untouchable(), player) <= 0) {
      return;
    }
    int level = getActiveLevel(player);
    int ward = ward(player);
    if (level > 0 && ward > 0
        && ThreadLocalRandom.current().nextDouble() < ward * byLevel(getConfig().chancePerLevelByLevel, level)) {
      e.setCancelled(true);
      AgilityDodge.sidestep(this, player, shot);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot != null && e.entity() instanceof PlayerRef player && ward(player) > 0) {
      fire(player, null, player.location(), Mutations.farmed(player, shot.shooter()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.world().spawnExperience(player.location().position(), byLevel(getConfig().xpByLevel, use.level()));
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(LAYER_WARD).forTicks(12));
    }
    cue(player.location(), AgilityMoves.cue(CUE_WARD, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  /** Projectile Protection levels on the leggings and boots. */
  private static int ward(PlayerRef player) {
    return level(player.inventory().armor(EquipmentSlot.LEGS)) + level(player.inventory().armor(EquipmentSlot.FEET));
  }

  private static int level(ItemRef item) {
    return item == null || item.isEmpty() ? 0 : item.enchantmentLevel(PROJECTILE_PROTECTION);
  }

  @ConfigDescription("Projectile Protection on legs and feet adds to Untouchable's sidestep and pays experience for each.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra sidestep chance per Projectile Protection level at levels 1, 2 and 3.", impact = "Higher values slip more shots.")
    double[] chancePerLevelByLevel = {0.03D, 0.05D, 0.07D};
    @ConfigDoc(value = "Experience dropped per sidestep at levels 1, 2 and 3.", impact = "Higher values pay more for each dodge.")
    int[] xpByLevel = {1, 2, 3};
  }
}
