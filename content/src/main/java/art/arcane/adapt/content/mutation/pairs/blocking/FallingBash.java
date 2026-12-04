package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/** Blocking leading Kinetics, second ability: a Bulwark Bash lands harder the further you fell, as a mace smash does. */
public final class FallingBash extends ShieldAbility<FallingBash.Config> {
  private final Map<UUID, Float> falls = playerState();

  public FallingBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerBlockByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().maxExtraDamage, 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void falling(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef striker && getActiveLevel(striker) > 0) {
      falls.put(striker.uuid(), striker.fallDistance());
    }
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    fire(striker, target, null, false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    Float fell = falls.remove(use.player().uuid());
    double drop = fell == null ? 0D : fell - getConfig().freeFallBlocks;
    if (hit == null || drop <= 0D) {
      return Outcome.MISSED;
    }
    double extra = Math.min(getConfig().maxExtraDamage, drop * byLevel(getConfig().damagePerBlockByLevel, use.level()));
    hit.setDamage(hit.damage() + extra);
    LivingRef target = use.target();
    Loc at = target == null ? use.player().location() : target.location();
    GuardFx.shock(at, Math.min(6.0D, 1.5D + (drop * 0.35D)), Math.min(1.0D, drop / 10.0D), use.player());
    GuardFx.cue(this, at, BlockingDeclarations.CUE_BASH, FxArgs.builder().number("fall", drop).build(), FxPriority.COMBAT,
        use.player(), (FxEmitter emitter) -> emitter
            .particle(Particles.CLOUD, 10, 0, 0.4D, 0.1D, 0.4D, 0.05D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.6F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bulwark Bash deals extra damage for each block you fell before the strike.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage per block fallen at levels 1, 2 and 3.", impact = "Higher values make falling bashes hit harder.")
    double[] damagePerBlockByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most extra damage one bash gains from a fall.", impact = "Higher values let long drops hit harder.")
    double maxExtraDamage = 8D;
    @ConfigDoc(value = "Blocks of fall that add nothing, as a normal jump crit falls this far.", impact = "Higher values need a bigger drop before damage is added.")
    double freeFallBlocks = 1D;
  }
}
