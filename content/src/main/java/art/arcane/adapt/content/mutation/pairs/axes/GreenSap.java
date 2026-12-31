package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Herbalism, second ability: a full-strength axe hit on a living creature heals the swinger while they
 * are hurt and well fed, paid for with one food point, saturation first.
 */
public final class GreenSap extends PairAbility<GreenSap.Config> {
  /** Share of a full hit vanilla deals at no charge; the rest grows with the square of the charge. */
  private static final double WEAK_SHARE = 0.2D;
  private final Map<UUID, Swing> swings = new ConcurrentHashMap<>();

  public GreenSap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 1), 1);
  }

  @Override
  public void unregister() {
    swings.clear();
    super.unregister();
  }

  /** The charge is read before vanilla resets it; the damage event comes too late for it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PrePlayerAttackEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.willAttack() || !(e.attacked() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    swings.put(player.uuid(), new Swing(target.uuid(), AdaptApi.clock().tick(), player.attackStrength()));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null) {
      return;
    }
    PlayerRef player = hit.attacker();
    LivingRef target = hit.target();
    float charge = charge(player, target, e.damage());
    if (target.has(EntityTrait.ARMOR_STAND) || player.uuid().equals(target.tameOwner()) || charge < getConfig().minCharge
        || player.health() >= player.maxHealth() || player.foodLevel() <= getConfig().minFood) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    swings.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null || player.foodLevel() <= getConfig().minFood) {
      return Outcome.MISSED;
    }
    double healed = player.regainHealth(byLevel(getConfig().healByLevel, use.level()), EntityRegainHealthEvent.Reason.MAGIC);
    if (healed <= 0D) {
      return Outcome.MISSED;
    }
    spendFood(player, getConfig().foodCost);
    addStat(player, "axes.green-sap.healed", healed);
    show(player, target, healed);
    return Outcome.QUIET;
  }

  /** Takes {@code points} of food, from saturation while it lasts and then from the hunger bar. */
  static void spendFood(PlayerRef player, double points) {
    float saturation = player.saturation();
    if (saturation >= points) {
      player.setSaturation((float) (saturation - points));
      return;
    }
    player.setSaturation(0F);
    player.setFoodLevel(Math.max(0, player.foodLevel() - (int) Math.ceil(points - saturation)));
  }

  /**
   * The swing's charge: as read before the attack when the platform posted it for this target this tick or the last,
   * else read back from the damage against the player's attack damage (Spigot posts no pre-attack event).
   */
  private float charge(PlayerRef player, LivingRef target, double damage) {
    Swing swing = swings.remove(player.uuid());
    if (swing != null && swing.target().equals(target.uuid()) && AdaptApi.clock().tick() - swing.tick() <= 1L) {
      return swing.charge();
    }
    double full = player.attributeValue(Attributes.ATTACK_DAMAGE);
    if (Double.isNaN(full) || full <= 0D || damage >= full) {
      return 1F;
    }
    double share = Math.max(0D, (damage / full - WEAK_SHARE) / (1D - WEAK_SHARE));
    return (float) Math.min(1D, Math.sqrt(share));
  }

  /** Leaf flecks drift from the contact on the creature back to the swinger's hand, with a soft bite. */
  private void show(PlayerRef player, LivingRef target, double healed) {
    Loc contact = FxAnchors.contact(target, player.location());
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    Vec3 offset = hand.position().subtract(contact.position());
    cue(contact, new FxCue(AxesDeclarations.CUE_GREEN_SAP, FxArgs.builder().vector("to", hand.position())
            .number("healed", healed).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .line(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.6F), offset.x(), offset.y(), offset.z(), 5)
            .particle(Particles.dust(SkillMaterial.AXES_BARK, 0.6F), 2, 0D, 0D, 0D, 0.15D, 0.02D)
            .sound(Sounds.ENTITY_GENERIC_EAT, getConfig().eatVolume, 1.3F));
  }

  /** One swing's charge, read before vanilla reset it. */
  private record Swing(UUID target, long tick, float charge) {
  }

  @ConfigDescription("Full-strength axe hits heal you, paid for in food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health healed per qualifying hit at levels 1, 2 and 3.", impact = "Higher values heal more per hit.")
    double[] healByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Food points one heal costs; saturation pays first.", impact = "Higher values empty the food bar faster.")
    double foodCost = 1D;
    @ConfigDoc(value = "Food level at or below which hits stop healing.", impact = "Higher values keep more food in reserve.")
    int minFood = 6;
    @ConfigDoc(value = "Attack charge from 0 to 1 a hit needs to heal.", impact = "Lower values let quicker, weaker swings heal.")
    float minCharge = 0.9F;
    @ConfigDoc(value = "Volume of the soft bite heard on each heal.", impact = "Higher values make each heal louder.")
    float eatVolume = 0.2F;

    public Config() {
      cooldownMillisByLevel = new long[]{500L, 500L, 500L};
    }
  }
}
