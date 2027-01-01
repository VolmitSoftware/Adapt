package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Unarmed leading Enchanting, first ability: Unbroken Combo's finisher strips experience out of a mob, once per mob. */
public final class StrippingBlow extends PairAbility<StrippingBlow.Config> {
  private static final DataKey<Boolean> STRIPPED = DataKey.adapt("unarmed_stripped", DataCodecs.BOOLEAN);

  public StrippingBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
    requires(UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().experienceByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim instanceof PlayerRef || getActiveLevel(player) <= 0 || victim.data().has(STRIPPED)) {
      return;
    }
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (combo != null && combo.finished(player, e)) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null || !victim.isValid() || victim.data().has(STRIPPED)) {
      return Outcome.MISSED;
    }
    victim.data().set(STRIPPED, true);
    victim.world().spawnExperience(victim.location().position(), byLevel(getConfig().experienceByLevel, use.level()));
    PlayerRef player = use.player();
    Loc contact = FxAnchors.contact(victim, player.location());
    Fx.cue(this, contact, new FxCue(UnarmedDeclarations.cue("stripping"), FxArgs.builder().vector("direction",
            victim.location().position().subtract(player.location().position())).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 8, 0D, 0D, 0D, 0.3D, 0.5D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.4F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Unbroken Combo's finisher strips experience out of a mob, once per mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points the finisher strips out of a mob at levels 1, 2 and 3.", impact = "Higher values pay more per mob.")
    int[] experienceByLevel = {5, 10, 15};
  }
}
