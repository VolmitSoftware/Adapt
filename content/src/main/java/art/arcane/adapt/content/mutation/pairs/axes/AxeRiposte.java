package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Swords, second ability: Riposte Window arms for your axe too. The first axe hit inside the window gets
 * the riposte bonus and puts Sunder stacks on the target.
 */
public final class AxeRiposte extends PairAbility<AxeRiposte.Config> {
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final Id CRIT = Id.minecraft("entity.player.attack.crit");
  private static final Id AXE_SCRAPE = Id.minecraft("item.axe.scrape");
  private final Map<UUID, Long> nextCut = playerState();
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final Map<UUID, Bleed> wounds = new ConcurrentHashMap<>();

  private record Bleed(UUID player, long started) {
  }

  public AxeRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().criticalBonus, level), 1), 2);
    statLore(v, Format.duration(byLevel(getConfig().criticalTicks, level) * 50L, 0), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void critical(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !e.isCritical() || e.finalDamage() <= 0D || AbilityDamage.dealing()) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || !eligible(hit.attacker(), hit.target())) {
      return;
    }
    PlayerRef player = hit.attacker();
    long tick = AdaptApi.clock().tick();
    if (nextCut.getOrDefault(player.uuid(), Long.MIN_VALUE) > tick) {
      return;
    }
    nextCut.put(player.uuid(), tick + byLevel(getConfig().criticalTicks, hit.level()));
    double bonus = byLevel(getConfig().criticalBonus, hit.level());
    cut(player, hit.target(), bonus, tick);
    for (LivingRef target : AxesKit.cleaveTargets(arc, player, hit.target())) {
      if (eligible(player, target)) {
        cut(player, target, bonus, tick);
      }
    }
  }

  private boolean eligible(PlayerRef player, LivingRef target) {
    return player.isOnline() && !player.isDead() && target.isValid() && !target.isDead()
        && AdaptApi.scheduler().owns(player) && player.location().sameWorld(target.location())
        && (target instanceof PlayerRef || !TargetRules.claimed(target)) && getActiveDamageLevel(player, target) > 0
        && TargetRules.harmable(this, player, target) && !Mutations.farmed(player, target);
  }

  private void cut(PlayerRef player, LivingRef target, double damage, long tick) {
    Bleed wound = new Bleed(player.uuid(), tick);
    wounds.put(target.uuid(), wound);
    pulse(player, target, wound, getConfig().pulses, damage);
  }

  private void pulse(PlayerRef player, LivingRef target, Bleed wound, int remaining, double damage) {
    UUID id = target.uuid();
    Runnable end = () -> wounds.remove(id, wound);
    int delay = remaining == getConfig().pulses ? 1 : getConfig().intervalTicks;
    if (!AdaptApi.scheduler().runEntity(target, () -> {
      if (wounds.get(id) != wound || !eligible(player, target)) {
        end.run();
        return;
      }
      AbilityDamage.deal(target, damage, player);
      if (!target.isDead()) {
        fx(target.location().add(0D, target.height() * 0.6D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .burst(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.75F), 2, 0.12D);
      }
      if (remaining > 0 && !target.isDead()) {
        pulse(player, target, wound, remaining - 1, getConfig().bleedDamage);
      } else {
        end.run();
      }
    }, Math.max(1, delay), end)) {
      end.run();
    }
  }

  @Override
  public void unregister() {
    wounds.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    SwordsRiposteWindow riposte = owned(SwordsRiposteWindow.ID, SwordsRiposteWindow.class);
    if (hit == null || riposte == null || !riposte.isEnabled()
        || riposte.riposteUntil.getOrDefault(hit.attacker().uuid(), 0L) < System.currentTimeMillis()) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    SwordsRiposteWindow riposte = owned(SwordsRiposteWindow.ID, SwordsRiposteWindow.class);
    if (e == null || target == null || riposte == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    riposte.riposteUntil.remove(player.uuid());
    e.setDamage(e.damage() * (1D + riposte.getDamageBonus(Math.max(1, AxesKit.level(player, riposte)))));
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    if (cleave != null) {
      cleave.shred(player, target, byLevel(getConfig().stacksByLevel, use.level()));
    }
    Vec3 look = player.eyeLocation().direction();
    Loc contact = target.location().add(0D, target.height() * FxAnchors.CONTACT_HEIGHT, 0D);
    Fx.cue(this, contact, new FxCue(AxesDeclarations.CUE_RIPOSTE_GLINT, FxArgs.builder().vector("direction", look).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 5, look.x() * 0.2D, 0D, look.z() * 0.2D, 0.15D, 0.1D)
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(IRON_BLOCK)), 3, 0D, 0D, 0D, 0.15D, 0.05D)
            .chord(CRIT, 0.8F, 0.85F, AXE_SCRAPE, 0.4F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Riposte Window arms for your axe; the riposte hit also puts Sunder stacks on the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks the riposte puts on at levels 1, 2 and 3.", impact = "Higher values crack armor faster.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Extra damage to creatures in a critical arc at each level.", impact = "Higher values strengthen the opening cut.")
    double[] criticalBonus = {3.5D, 5D, 6.5D};
    @ConfigDoc(value = "Ticks between critical arcs at each level.", impact = "Higher values space cuts farther apart.")
    int[] criticalTicks = {120, 100, 80};
    @ConfigDoc(value = "Ticks between bleed pulses.", impact = "Higher values spread the damage over more time.")
    int intervalTicks = 5;
    @ConfigDoc(value = "Bleed pulses after the initial cut.", impact = "Higher values prolong the bleed.")
    int pulses = 16;
    @ConfigDoc(value = "Damage per bleed pulse.", impact = "Higher values deepen the wound.")
    double bleedDamage = 0.6D;
  }
}
