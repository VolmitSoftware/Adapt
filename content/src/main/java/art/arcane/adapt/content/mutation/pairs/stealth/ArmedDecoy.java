package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Stealth leading Axes, second ability: while you hold an axe, a hunter striking your Shadow Decoy takes a Cleave hit
 * back and Sunder stacks.
 */
public final class ArmedDecoy extends PairAbility<ArmedDecoy.Config> {
  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.adapt("stealth_armed_decoy_sunder"),
      (LivingRef shredded) -> {
      }, (PlayerRef owner) -> {
      });

  public ArmedDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().sunderStacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    StealthKit.DecoyHit hit = StealthKit.decoyHit(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || !ItemKinds.isAxe(hit.owner().inventory().mainHand())) {
      return;
    }
    if (fire(hit.owner(), hit.attacker(), hit.decoy().location(), false, hit)) {
      StealthKit.swingBack(hit.decoy(), Hand.MAIN_HAND);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthKit.DecoyHit hit = context(StealthKit.DecoyHit.class);
    PlayerRef owner = use.player();
    if (hit == null || !canDamageTarget(owner, hit.attacker())) {
      return Outcome.MISSED;
    }
    LivingRef attacker = hit.attacker();
    attacker.damage(owner.attributeValue(Attributes.ATTACK_DAMAGE) * getConfig().cleaveShare, owner);
    int stacks = byLevel(getConfig().sunderStacksByLevel, use.level());
    for (int stack = 0; stack < stacks; stack++) {
      sunder.apply(owner, attacker, stacks, getConfig().shredPerStack, getConfig().toughnessShredRatio,
          getConfig().sunderTicks);
    }
    cue(attacker.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("decoy_counter")), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)
        .burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    sunder.clear();
    super.unregister();
  }

  @ConfigDescription("A hunter striking your decoy while you hold an axe takes a Cleave hit and Sunder stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks put on the hunter at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] sunderStacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of your attack damage the Cleave hit back deals.", impact = "Higher values punish hunters harder.")
    double cleaveShare = 0.5D;
    @ConfigDoc(value = "Armor points removed per Sunder stack.", impact = "Higher values strip more armor per stack.")
    double shredPerStack = 2D;
    @ConfigDoc(value = "Share of each stack's armor shred also taken from armor toughness.", impact = "Higher values bite harder on tough armor.")
    double toughnessShredRatio = 0.5D;
    @ConfigDoc(value = "How long the Sunder stacks last, in ticks.", impact = "Higher values keep the armor down longer.")
    int sunderTicks = 120;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 1_500L, 1_000L};
    }
  }
}
