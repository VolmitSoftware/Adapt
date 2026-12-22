package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Blocking, third ability: a melee hit Mirror Guard cancels arms your next hit on that attacker. The hit
 * deals the cancelled damage again, ignoring armor, and Crimson Tide heals you for it past its per-second cap.
 */
public final class BoneRiposte extends PairAbility<BoneRiposte.Config> {
  private final Map<UUID, Armed> armed = playerState();
  private Subscription cancelHook = Subscription.NONE;

  public BoneRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(MirrorGuard.ID, CrimsonTide.ID);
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
    cancelHook = MirrorGuard.onCancel(this::cancelled);
  }

  @Override
  public void unregister() {
    cancelHook.cancel();
    armed.clear();
    super.unregister();
  }

  /** Mirror Guard cancelled {@code hit}: a living melee attacker is marked for the next blow. */
  void cancelled(PlayerRef player, EntityDamageByEntityEvent hit) {
    if (getActiveLevel(player) <= 0 || hit.cause() != DamageCause.ENTITY_ATTACK || !(hit.damager() instanceof LivingRef attacker)
        || attacker.uuid().equals(player.uuid()) || !(hit.damage() > 0D)) {
      return;
    }
    fire(player, attacker, null, false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (hit == null || use.target() == null) {
      return Outcome.MISSED;
    }
    long until = System.currentTimeMillis() + getConfig().windowMillis;
    armed.put(player.uuid(), new Armed(use.target().uuid(), hit.damage(), until));
    Hand hand = BlockingShields.isShield(player.inventory().offHand()) ? Hand.OFF_HAND : Hand.MAIN_HAND;
    Loc rim = FxAnchors.shield(player, hand);
    TragoulCues.play(this, rim, TragOulDeclarations.CUE_BONE_RIPOSTE, FxArgs.builder().integer("phase", 0).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 4, 0.2D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.2F));
    return Outcome.QUIET;
  }

  /** The charged hit: the cancelled damage again on the same attacker, inside the window. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()) {
      return;
    }
    Armed charge = armed.get(player.uuid());
    if (charge == null) {
      return;
    }
    if (System.currentTimeMillis() > charge.until() || getActiveLevel(player) <= 0) {
      armed.remove(player.uuid());
      return;
    }
    if (!charge.attacker().equals(target.uuid())) {
      return;
    }
    armed.remove(player.uuid());
    double cap = target instanceof PlayerRef ? getConfig().playerMaxBonus : getConfig().maxBonus;
    double extra = Math.min(cap, charge.damage() * byLevel(getConfig().shareByLevel, getActiveLevel(player)));
    if (extra > 0D) {
      strike(player, target, extra);
    }
  }

  private void strike(PlayerRef player, LivingRef target, double extra) {
    boolean farmed = Mutations.farmed(player, target);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
        return;
      }
      double before = target.health();
      AbilityDamage.deal(target, extra, player);
      double dealt = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
      Loc contact = FxAnchors.contact(target, player.location());
      TragoulCues.play(this, contact, TragOulDeclarations.CUE_BONE_RIPOSTE,
          TragoulCues.toward(contact, player.location().add(0D, 1D, 0D)).integer("phase", 1).build(), FxPriority.COMBAT, player,
          (FxEmitter fx) -> fx.burst(Particles.CRIT, 8, 0.3D).sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.7F, 0.8F));
      if (dealt > 0D && !farmed) {
        AdaptApi.scheduler().runEntity(player, () -> ThornsHits.heal(player, dealt, true));
      }
    });
  }

  private record Armed(UUID attacker, double damage, long until) {
  }

  @ConfigDescription("A melee hit Mirror Guard cancels arms your next hit on that attacker to deal the cancelled damage again and heal you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the cancelled hit the charged hit deals again, at levels 1, 2 and 3.", impact = "Higher values make the counter and the heal bigger.")
    double[] shareByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most extra damage one charged hit deals to a mob.", impact = "Higher values let heavy hitters be answered in full.")
    double maxBonus = 20D;
    @ConfigDoc(value = "Most extra damage one charged hit deals to a player.", impact = "Higher values make the counter hit players harder.")
    double playerMaxBonus = 8D;
    @ConfigDoc(value = "Milliseconds after the cancel in which the charged hit still counts.", impact = "Higher values give more time to swing back.")
    long windowMillis = 2_500L;
  }
}
