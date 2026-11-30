package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;

/**
 * TragOul leading Axes, second ability: your servants rise with axes, and their axe hits put Sunder stacks on the
 * target; from level 2 they knock down raised shields as Shield Splitter does.
 */
public final class HatchetServants extends ServantRaiseAbility<HatchetServants.Config> {
  private static final Id AXE = Id.minecraft("iron_axe");
  private static final Id SHIELD = Id.minecraft("shield");

  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.adapt("tragoul-hatchet-servants"),
      (LivingRef target) -> {
      }, (PlayerRef attacker) -> {
      });
  private final ServantWindows windows = new ServantWindows();

  public HatchetServants(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().sunderCapByLevel, level), 1);
    statLore(v, level >= getConfig().shieldLevel ? "on" : "off", 2);
  }

  @Override
  public void unregister() {
    sunder.clear();
    super.unregister();
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return true;
  }

  @Override
  protected void raised(PlayerRef player, MobRef servant) {
    ItemRef held = servant.equipment(EquipmentSlot.MAIN_HAND);
    if (held == null || held.isEmpty() || !held.type().path().endsWith("_axe")) {
      servant.setEquipment(EquipmentSlot.MAIN_HAND, AdaptApi.platform().host().items().create(AXE));
      servant.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0F);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof MobRef servant)
        || !(e.entity() instanceof LivingRef victim) || victim.isDead()) {
      return;
    }
    ItemRef held = servant.equipment(EquipmentSlot.MAIN_HAND);
    UUID ownerId = TragoulSkeletalServant.getServantOwnerId(servant);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0 || held == null || !held.type().path().endsWith("_axe")) {
      return;
    }
    if (windows.isOpen(owner)) {
      split(owner, victim, getActiveLevel(owner));
    } else {
      fire(owner, null, victim.location(), false, victim);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = context(LivingRef.class);
    if (victim == null || victim.isDead()) {
      return Outcome.MISSED;
    }
    split(use.player(), victim, use.level());
    windows.open(use.player(), getConfig().windowTicks);
    fx(victim.location().add(0, victim.height() * 0.6D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .sound(Sounds.ITEM_AXE_STRIP, 0.6F, 0.8F);
    return Outcome.lasting(use.player(), getConfig().windowTicks);
  }

  private void split(PlayerRef owner, LivingRef victim, int level) {
    sunder.apply(owner, victim, byLevel(getConfig().sunderCapByLevel, level), getConfig().armorPerStack,
        getConfig().toughnessRatio, getConfig().sunderTicks);
    if (level >= getConfig().shieldLevel && victim instanceof PlayerRef blocker && blocker.isBlocking()) {
      AdaptApi.scheduler().runEntity(blocker, () -> blocker.setCooldown(SHIELD,
          Math.max(blocker.cooldownTicks(SHIELD), getConfig().shieldDisableTicks)));
      fx(victim.location().add(0, victim.height() * 0.6D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
          .sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 0.9F);
    }
  }

  @ConfigDescription("Servants rise with axes, and their axe hits sunder armor and, from level 2, knock down shields.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Sunder stacks servant hits build on one target at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] sunderCapByLevel = {2, 3, 4};
    @ConfigDoc(value = "Armor removed per Sunder stack.", impact = "Higher values strip more armor per hit.")
    double armorPerStack = 1.5D;
    @ConfigDoc(value = "Armor toughness removed per stack, as a share of the armor removed.", impact = "Higher values also strip toughness.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the Sunder stacks last after the last hit.", impact = "Higher values keep armor open longer.")
    int sunderTicks = 100;
    @ConfigDoc(value = "Lowest level at which servant hits knock down raised shields.", impact = "Lower values break shields sooner.")
    int shieldLevel = 2;
    @ConfigDoc(value = "Ticks a knocked down shield cannot be raised.", impact = "Higher values keep shields down longer.")
    int shieldDisableTicks = 100;
    @ConfigDoc(value = "Ticks the ability stays active after it fires before its cue may play again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
