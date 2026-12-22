package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosDebt;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Chronos, third ability: each payback pulse of Second Chance's deferred damage is lifted off you and
 * dealt, enlarged, to the nearest burning or seared hostile mob in range. With none in range the pulse lands on you as
 * usual. Players are never the target.
 */
public final class BorrowedHeat extends PairAbility<BorrowedHeat.Config> {
  private static final Id HAT = Id.minecraft("block.note_block.hat");
  private static final Id BLAZE_HURT = Id.minecraft("entity.blaze.hurt");

  private Subscription redirect = Subscription.NONE;

  public BorrowedHeat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(SecondChance.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    redirect.cancel();
    redirect = ChronosDebt.redirectPulse(this::take);
  }

  @Override
  public void unregister() {
    redirect.cancel();
    redirect = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().multiplierByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private boolean take(PlayerRef player, double pulse) {
    if (!isEnabled() || pulse <= 0D || getActiveLevel(player) <= 0) {
      return false;
    }
    Paid paid = new Paid(pulse);
    fire(player, null, player.location(), false, paid);
    return paid.taken;
  }

  @Override
  public Outcome run(BlockUse use) {
    Paid paid = context(Paid.class);
    PlayerRef player = use.player();
    if (paid == null) {
      return Outcome.MISSED;
    }
    LivingRef payer = nearestBurning(player, byLevel(getConfig().rangeByLevel, use.level()));
    if (payer == null) {
      return Outcome.MISSED;
    }
    double owed = paid.pulse * byLevel(getConfig().multiplierByLevel, use.level());
    paid.taken = true;
    if (!Mutations.farmed(player, payer)) {
      addStat(player, "nether.borrowed-heat.damage", owed);
    }
    AbilityDamage.deal(payer, owed, player);
    Loc from = player.location().add(0D, 1D, 0D);
    cue(from, new FxCue(NetherDeclarations.Cues.BORROWED_HEAT, FxArgs.builder().entity("target", payer.uuid())
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 3, 0.2D).sound(HAT, 0.5F, 1.2F)
            .sound(BLAZE_HURT, 0.3F, 1.6F));
    return Outcome.QUIET;
  }

  private @Nullable LivingRef nearestBurning(PlayerRef player, double range) {
    Loc here = player.location();
    LivingRef best = null;
    double bestDistance = range * range;
    for (EntityRef nearby : here.world().nearbyEntities(here.position(), range, range, range)) {
      if (!(nearby instanceof LivingRef living) || living instanceof PlayerRef || living.isDead() || !living.isValid()
          || living.has(EntityTrait.ARMOR_STAND) || Minions.isMinion(living) || !NetherBurn.burningOrSeared(living)
          || !TargetRules.harmable(this, player, living) || isProtectedFriendly(player, living)) {
        continue;
      }
      double distance = living.location().distanceSquared(here);
      if (distance <= bestDistance) {
        bestDistance = distance;
        best = living;
      }
    }
    return best;
  }

  /** One pulse offered to the ability; {@code taken} says whether a burning mob paid it. */
  private static final class Paid {
    private final double pulse;
    private boolean taken;

    private Paid(double pulse) {
      this.pulse = pulse;
    }
  }

  @ConfigDescription("Second Chance's payback pulses are paid by burning mobs near you instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far a burning mob can be and still pay a pulse, in blocks, at levels 1, 2 and 3.", impact = "Higher values find payers further away.")
    double[] rangeByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Share of the pulse the paying mob takes, at levels 1, 2 and 3.", impact = "Higher values hurt the payer more; you are released from the pulse itself.")
    double[] multiplierByLevel = {1D, 1.25D, 1.5D};
  }
}
