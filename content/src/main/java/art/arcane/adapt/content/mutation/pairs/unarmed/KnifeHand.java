package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Axes, first ability: every bare-hand hit counts as an axe hit for Sundering Cleave. It shreds the
 * target and, at most once every half second, cleaves the creatures beside it for a share of the punch scaled by the
 * punch's attack strength.
 */
public final class KnifeHand extends PairAbility<KnifeHand.Config> {
  static final Id CUE = UnarmedDeclarations.cue("knife_hand");
  /** Vanilla scales a melee hit by 0.2 plus 0.8 times the charge squared. */
  private static final double WEAK_SHARE = 0.2D;

  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  /** Player, then the charge read before vanilla reset it for the swing. */
  private final Map<UUID, Swing> swings = new ConcurrentHashMap<>();
  /** Player, then the server tick of their last cleave. */
  private final Map<UUID, Long> lastCleave = new ConcurrentHashMap<>();

  public KnifeHand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().capByLevel, level), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    swings.clear();
    lastCleave.clear();
    arc.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrePlayerAttackEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.willAttack() || !(e.attacked() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    swings.put(player.uuid(), new Swing(target.uuid(), AdaptApi.clock().tick(), player.attackStrength()));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player)) {
      return;
    }
    fire(player, target, target.location(), false, new Punch(target, e.damage(), strength(player, target, e.damage())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    swings.remove(e.player().uuid());
    lastCleave.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Punch punch = context(Punch.class);
    PlayerRef player = use.player();
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    if (punch == null || cleave == null) {
      return Outcome.MISSED;
    }
    LivingRef target = punch.target();
    cleave.shred(player, target, 1);
    long now = AdaptApi.clock().tick();
    Long last = lastCleave.get(player.uuid());
    double share = byLevel(getConfig().shareByLevel, use.level()) * punch.strength();
    if ((last != null && now - last < spacingTicks()) || share <= 0D || punch.damage() <= 0D) {
      return Outcome.QUIET;
    }
    lastCleave.put(player.uuid(), now);
    List<LivingRef> struck = arcTargets(player, target, cleave, byLevel(getConfig().capByLevel, use.level()));
    long wall = AdaptApi.clock().millis();
    for (LivingRef other : struck) {
      double damage = punch.damage() * share * (other instanceof PlayerRef ? getConfig().playerShare : 1D);
      arc.strike(other, player, damage, wall, (LivingRef hit) -> cleave.shred(player, hit, 1));
    }
    show(player, target, struck.size());
    return Outcome.QUIET;
  }

  /** Sundering Cleave's arc round {@code target} at the player's level of it, capped at {@code cap}, pets left out. */
  private List<LivingRef> arcTargets(PlayerRef player, LivingRef target, SunderingCleave cleave, int cap) {
    int level = Math.max(1, cleave.getActiveLevel(player));
    List<LivingRef> found = arc.targets(player, target, cleave.getRadius(), cleave.getHalfArcDegrees(level),
        Math.min(cap, cleave.getMaxTargets()), cleave.preferenceEnabled(player, AxePreferences.PLAYERS),
        cleave.ignoresPassive(player));
    List<LivingRef> kept = new ArrayList<>(found.size());
    for (LivingRef living : found) {
      if (!player.uuid().equals(living.tameOwner())) {
        kept.add(living);
      }
    }
    return kept;
  }

  /**
   * The punch's attack strength: the charge read before the swing when the platform posted one for this target this
   * tick or the last, else read back from the damage against the player's attack damage.
   */
  private float strength(PlayerRef player, LivingRef target, double damage) {
    Swing swing = swings.remove(player.uuid());
    if (swing != null && swing.target().equals(target.uuid()) && AdaptApi.clock().tick() - swing.tick() <= 1L) {
      return swing.strength();
    }
    return inferred(damage, player.attributeValue(Attributes.ATTACK_DAMAGE));
  }

  /** The charge that turns a full hit of {@code full} into {@code damage}; 1 when either is unknown. */
  static float inferred(double damage, double full) {
    if (Double.isNaN(full) || full <= 0D || damage >= full) {
      return 1F;
    }
    double share = Math.max(0D, (damage / full - WEAK_SHARE) / (1D - WEAK_SHARE));
    return (float) Math.min(1D, Math.sqrt(share));
  }

  private long spacingTicks() {
    return Math.max(0L, getConfig().cleaveSpacingMillis / 50L);
  }

  /** A bark arc trails the punch out through the cleaved creatures, strip sound under it. */
  private void show(PlayerRef player, LivingRef target, int struck) {
    Loc feet = player.location();
    Loc contact = FxAnchors.contact(target, feet);
    Vec3 offset = contact.position().subtract(feet.position());
    double reach = Math.max(1D, offset.length());
    cue(feet, new FxCue(CUE, FxArgs.builder().vector("contact", contact.position())
            .vector("direction", UnarmedKit.flatLook(player)).number("reach", reach).integer("struck", struck).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.AXES_BARK, 0.7F), 6, offset.x(), offset.y(), offset.z(), 0.4D, 0.02D)
            .particle(Particles.SWEEP_ATTACK, 1, offset.x(), offset.y(), offset.z(), 0D, 0D)
            .sound(Sounds.ITEM_AXE_STRIP, 0.4F, 1.2F));
  }

  /** The punch that fired: its target, damage at this point and attack strength. */
  private record Punch(LivingRef target, double damage, float strength) {
  }

  /** One swing's charge, read before vanilla reset it. */
  private record Swing(UUID target, long tick, float strength) {
  }

  @ConfigDescription("Bare-hand hits shred armor like an axe and cleave the creatures beside the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the punch each cleaved creature takes at levels 1, 2 and 3, before attack strength.", impact = "Higher values make the cleave hit harder.")
    double[] shareByLevel = {0.4D, 0.5D, 0.6D};
    @ConfigDoc(value = "Most creatures one cleave strikes at levels 1, 2 and 3.", impact = "Higher values reach deeper into a crowd.")
    int[] capByLevel = {4, 6, 8};
    @ConfigDoc(value = "Least time between two cleaves from one player, in milliseconds.", impact = "Lower values let fast punches cleave more often.")
    long cleaveSpacingMillis = 500L;
    @ConfigDoc(value = "Share of the cleave damage players caught in the arc take.", impact = "Higher values make the cleave hurt players more.")
    double playerShare = 0.5D;
  }
}
