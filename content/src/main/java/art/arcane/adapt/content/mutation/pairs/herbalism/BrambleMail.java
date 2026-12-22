package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Enchanting, third ability: while you wear Thorns, a share of every melee hit Iron Stomach absorbs
 * is thrown back at the attacker as thorns damage, with no armour durability cost.
 */
public final class BrambleMail extends PairAbility<BrambleMail.Config> {
  static final String CUE = "bramble_mail";
  private static final Id THORNS = Id.minecraft("thorns");
  private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private final Map<UUID, Map<UUID, Long>> thrown = playerState();
  private Subscription absorb = Subscription.NONE;

  public BrambleMail(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(IronStomach.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    absorb = HerbalismHungerShield.onAbsorb((PlayerRef player, EntityDamageEvent hit, double absorbed, double incoming) ->
        reflect(player, hit, absorbed));
  }

  @Override
  public void unregister() {
    absorb.cancel();
    super.unregister();
  }

  private void reflect(PlayerRef player, EntityDamageEvent hit, double absorbed) {
    if (absorbed <= 0D || getActiveLevel(player) <= 0 || !(hit instanceof EntityDamageByEntityEvent byEntity)
        || byEntity.cause() != DamageCause.ENTITY_ATTACK && byEntity.cause() != DamageCause.ENTITY_SWEEP_ATTACK
        || !(byEntity.damager() instanceof LivingRef attacker) || !attacker.isValid() || attacker.isDead()
        || attacker.uuid().equals(player.uuid()) || thornsWorn(player) <= 0 || !ready(player, attacker)) {
      return;
    }
    fire(player, attacker, attacker.location(), false, new Absorbed(absorbed));
  }

  @Override
  public Outcome run(BlockUse use) {
    Absorbed hit = context(Absorbed.class);
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    int thorns = thornsWorn(player);
    if (hit == null || attacker == null || thorns <= 0 || attacker.isDead() || !TargetRules.harmable(this, player, attacker)) {
      return Outcome.MISSED;
    }
    double damage = Math.min(getConfig().cap,
        hit.absorbed() * byLevel(getConfig().shareByLevel, use.level()) + thorns * getConfig().perThornsLevel);
    if (damage <= 0D) {
      return Outcome.MISSED;
    }
    thrown.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(attacker.uuid(), AdaptApi.clock().millis());
    AbilityDamage.dealAs(attacker, damage, THORNS, player);
    addStat(player, "herbalism.bramble_mail.thrown", damage);
    Loc chest = FxAnchors.contact(player, attacker.location());
    Vec3 toward = attacker.location().position().subtract(player.location().position());
    HerbalismFidelity.cue(this, chest, CUE, FxArgs.builder().vector("direction", toward).integer("thorns", thorns).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 6, toward.x() * 0.1D, 0D, toward.z() * 0.1D, 0.25D, 0.05D));
    return Outcome.QUIET;
  }

  /** Thorns levels across the four armour pieces worn. */
  static int thornsWorn(PlayerRef player) {
    int levels = 0;
    for (EquipmentSlot slot : ARMOUR) {
      ItemRef piece = player.inventory().armor(slot);
      if (piece != null && !piece.isEmpty()) {
        levels += Math.max(0, piece.enchantments().getOrDefault(THORNS, 0));
      }
    }
    return levels;
  }

  private boolean ready(PlayerRef player, EntityRef attacker) {
    Map<UUID, Long> mine = thrown.get(player.uuid());
    Long last = mine == null ? null : mine.get(attacker.uuid());
    long now = AdaptApi.clock().millis();
    if (mine != null) {
      mine.values().removeIf((Long at) -> now - at >= getConfig().perAttackerMillis);
    }
    return last == null || now - last >= getConfig().perAttackerMillis;
  }

  private record Absorbed(double absorbed) {
  }

  @ConfigDescription("While you wear Thorns, a share of each melee hit Iron Stomach absorbs is thrown back at the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the damage Iron Stomach absorbed that the attacker takes at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values hurt attackers more.")
    double[] shareByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Extra damage thrown back for each Thorns level worn.", impact = "Higher values reward stacking Thorns.")
    double perThornsLevel = 1D;
    @ConfigDoc(value = "Most damage one hit throws back.", impact = "Higher values let big hits hurt the attacker more.")
    double cap = 10D;
    @ConfigDoc(value = "Least time before the same attacker is thrown back at again, in milliseconds.", impact = "Lower values punish fast attackers more often.")
    long perAttackerMillis = 500L;
  }
}
