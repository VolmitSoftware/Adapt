package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Enchanting leading Blocking, third ability: while your shield is raised, a rune circle cuts hits that reach your sides
 * and back, more with Protection on your armor. Against players it cuts less and breaks after a few hits.
 */
public final class SigilCircle extends PairAbility<SigilCircle.Config> {
  private final Map<UUID, Circle> circles = playerState();

  public SigilCircle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_cluster"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().baseCutByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().perProtectionLevel, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 3);
    statLore(v, Format.pc(getConfig().playerCap, 0), 4);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender) || e.damage() <= 0D || !defender.isBlocking()
        || getActiveLevel(defender) <= 0 || ShieldFlank.shield(defender) == null
        || ShieldFlank.covered(defender, e.damager(), getConfig().frontArcAlignment)) {
      return;
    }
    fire(defender, null, defender.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef defender = use.player();
    LivingRef attacker = BlockingParry.attacker(e.damager());
    boolean player = attacker instanceof PlayerRef && canDamageTarget(defender, attacker);
    long now = AdaptApi.clock().millis();
    Circle circle = circles.computeIfAbsent(defender.uuid(), (UUID id) -> new Circle());
    if (!circle.standing(now, getConfig())) {
      return Outcome.MISSED;
    }
    double cut = cut(defender, use.level());
    double cap = byLevel(getConfig().capByLevel, use.level());
    double applied = ShieldFlank.cut(e, defender, cut, player ? Math.min(cap, getConfig().playerCap) : cap);
    if (player) {
      circle.absorb(now, getConfig().playerHitsToBreak);
      if (circle.broken) {
        HudStatus.cooldown(defender, this, getConfig().reformMillis);
      }
    }
    flash(defender, e, applied);
    return Outcome.QUIET;
  }

  /** The share one flank hit is cut by before caps: the level's base plus Protection on the worn armor. */
  double cut(PlayerRef defender, int level) {
    return byLevel(getConfig().baseCutByLevel, level) + BlurWard.protectionLevels(defender) * getConfig().perProtectionLevel;
  }

  private void flash(PlayerRef defender, EntityDamageByEntityEvent e, double cut) {
    Vec3 toward = e.damager().location().position().subtract(defender.location().position()).withY(0D);
    FxArgs.Builder args = FxArgs.builder().number("cut", cut);
    if (toward.lengthSquared() > 1.0E-6D) {
      args.vector("dir", toward.normalize());
    }
    EnchantingCues.play(this, defender.location(), EnchantingDeclarations.CUE_SIGIL_CIRCLE, args.build(), FxPriority.COMBAT,
        defender, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 8, toward.x() * 0.6D, 0.1D, toward.z() * 0.6D, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.5F, 1.2F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    Circle circle = circles.get(e.player().uuid());
    if (circle != null && BlockingShields.isShield(e.item())) {
      circle.lowered = true;
    }
  }

  /** One player's circle: the player hits it took and, once broken, when it broke and whether the shield came down since. */
  private static final class Circle {
    private int absorbed;
    private long lastAbsorbed;
    private long brokenAt;
    private boolean broken;
    private boolean lowered;

    boolean standing(long now, Config config) {
      if (broken && lowered && now - brokenAt >= config.reformMillis) {
        broken = false;
        absorbed = 0;
      }
      if (!broken && absorbed > 0 && now - lastAbsorbed >= config.hitMemoryMillis) {
        absorbed = 0;
      }
      return !broken;
    }

    void absorb(long now, int limit) {
      absorbed++;
      lastAbsorbed = now;
      if (absorbed >= limit) {
        broken = true;
        lowered = false;
        brokenAt = now;
      }
    }
  }

  @ConfigDescription("While your shield is raised, a rune circle cuts hits to your sides and back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a flank hit the circle cuts at levels 1, 2 and 3, before Protection.", impact = "Higher values make flank hits weaker.")
    double[] baseCutByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Extra share cut for each Protection level on your worn armor.", impact = "Higher values reward Protection armor.")
    double perProtectionLevel = 0.02D;
    @ConfigDoc(value = "Largest share the circle and Rune Shield together cut from a flank hit by a mob, at levels 1, 2 and 3.", impact = "Higher values allow safer flanks.")
    double[] capByLevel = {0.5D, 0.6D, 0.7D};
    @ConfigDoc(value = "Largest share cut from a flank hit by a player.", impact = "Higher values make flanking players weaker.")
    double playerCap = 0.3D;
    @ConfigDoc(value = "Player hits the circle absorbs before it breaks.", impact = "Higher values keep the circle up longer against players.")
    int playerHitsToBreak = 4;
    @ConfigDoc(value = "Milliseconds a broken circle needs before it reforms when the shield is lowered and raised.", impact = "Higher values keep a broken circle down longer.")
    long reformMillis = 8_000L;
    @ConfigDoc(value = "Milliseconds without a player hit after which the circle forgets the hits it absorbed.", impact = "Higher values keep hits counting toward a break for longer.")
    long hitMemoryMillis = 10_000L;
    @ConfigDoc(value = "Lowest alignment between your facing and an attacker for the shield to cover the hit; 0 is the half plane in front.", impact = "Higher values narrow the shield's front.")
    double frontArcAlignment = 0D;
  }
}
