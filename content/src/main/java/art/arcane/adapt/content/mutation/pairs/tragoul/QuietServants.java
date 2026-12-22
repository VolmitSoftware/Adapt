package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthAssassinate;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Stealth, second ability: your servants move without a sound, and the first hit a servant lands on a
 * mob that was not after it carries part of Assassinate's multiplier.
 */
public final class QuietServants extends ServantRaiseAbility<QuietServants.Config> {
  private static final int MAX_TRACKED = 1024;

  private final Set<String> struck = ConcurrentHashMap.newKeySet();
  private final ServantWindows windows = new ServantWindows();

  public QuietServants(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_wool"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return true;
  }

  @Override
  protected void raised(PlayerRef player, MobRef servant) {
    servant.setSilent(true);
  }

  @Handle(priority = EventPriority.HIGH)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof MobRef servant) || !(e.entity() instanceof MobRef victim) || victim.isDead()) {
      return;
    }
    UUID ownerId = TragoulSkeletalServant.getServantOwnerId(servant);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    servant.setSilent(true);
    LivingRef seen = victim.target();
    String pair = servant.uuid() + ">" + victim.uuid();
    if ((seen != null && seen.uuid().equals(servant.uuid())) || !struck.add(pair)) {
      return;
    }
    if (struck.size() > MAX_TRACKED) {
      struck.clear();
    }
    if (windows.isOpen(owner)) {
      ambush(owner, e, getActiveLevel(owner));
    } else {
      fire(owner, null, victim.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    ambush(use.player(), hit, use.level());
    windows.open(use.player(), getConfig().windowTicks);
    return Outcome.lasting(use.player(), getConfig().windowTicks);
  }

  private void ambush(PlayerRef owner, EntityDamageByEntityEvent hit, int level) {
    double multiplier = assassinateMultiplier(owner);
    double bonus = Math.max(0D, multiplier - 1D) * byLevel(getConfig().shareByLevel, level);
    hit.setDamage(hit.damage() * (1D + bonus));
    if (bonus > 0D) {
      double body = hit.entity().height() * 0.6D;
      TragoulCues.play(this, hit.entity(), TragOulDeclarations.CUE_DARK_SLASH, FxArgs.EMPTY, FxPriority.COMBAT, owner,
          (FxEmitter fx) -> fx
              .particle(Particles.SWEEP_ATTACK, 1, 0D, body, 0D, 0D, 0D)
              .particle(Particles.SMOKE, 4, 0D, 0.1D, 0D, 0.25D, 0.01D)
              .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 1F), 2, 0D, body, 0D, 0.15D, 0D));
    }
  }

  /** Assassinate's multiplier at the owner's level, or at its first level when they have not learned it. */
  private static double assassinateMultiplier(PlayerRef owner) {
    StealthAssassinate assassinate = PairAbility.owned(StealthAssassinate.ID, StealthAssassinate.class);
    if (assassinate == null || !assassinate.isEnabled()) {
      return 1D;
    }
    int level = Mutations.level(assassinate, (Adaptation<?> held) -> held.getActiveLevel(owner));
    return assassinate.getMultiplier(Math.max(1, level));
  }

  @ConfigDescription("Servants are silent and their first hit on an unaware mob carries part of Assassinate's multiplier.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Assassinate's bonus a first hit carries at levels 1, 2 and 3.", impact = "Higher values make ambushes hit harder.")
    double[] shareByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Ticks the ability stays active after it fires before its cue may play again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
