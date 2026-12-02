package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Unarmed leading Golemancy, first ability: a creature you hurl toward one of your iron golems is caught and slammed by
 * it, and the slam counts toward your Combo Chain.
 */
public final class TagTeam extends HurlAbility<TagTeam.Config> {
  private static final Vec3 CATCH_OFFSET = new Vec3(0D, 2.6D, 0.6D);

  public TagTeam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    needs(PlatformNeed.attribute(Attributes.ATTACK_DAMAGE));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().slamShareByLevel, level), 0), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.landed()) {
        return true;
      }
      List<GolemHandle> golems = UnarmedGolems.near(player.uuid(), target.location(), getConfig().catchRadius,
          Set.of(GolemBody.IRON));
      if (golems.isEmpty()) {
        return false;
      }
      fire(player, target, target.location(), false, golems.get(0));
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (golem == null || target == null) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    double share = byLevel(getConfig().slamShareByLevel, use.level());
    if (HoldPort.current().available()) {
      HoldSpec spec = HoldSpec.builder(getConfig().maxCatchMass)
          .handOffset(CATCH_OFFSET)
          .breakFree(HoldSpec.BreakFree.NEVER)
          .maxTicks(getConfig().catchTicks)
          .onEnd((HoldEnd end) -> AdaptApi.scheduler().runEntity(target,
              () -> slam(player, target, body, share, -getConfig().slamDrop)))
          .build();
      Optional<Hold> hold = HoldPort.current().begin(body, target, spec);
      if (hold.isPresent()) {
        cue(target.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("tag_team_catch")), FxPriority.COMBAT,
            FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.6F, 1.4F));
        return Outcome.lasting(target, getConfig().catchTicks);
      }
    }
    slam(player, target, body, share, getConfig().slamLift);
    return Outcome.INSTANT;
  }

  private void slam(PlayerRef player, LivingRef target, MobRef body, double share, double lift) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    double attack = body.hasAttribute(Attributes.ATTACK_DAMAGE) ? body.attributeValue(Attributes.ATTACK_DAMAGE)
        : getConfig().fallbackAttack;
    AbilityDamage.deal(target, attack * share, player);
    target.setVelocity(new Vec3(0D, lift, 0D));
    body.swingHand(Hand.MAIN_HAND);
    UnarmedFx.shock(target.location(), 1.5D, 0.4D, player);
    UnarmedKit.buildCombo(player);
    cue(target.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("tag_team")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
        .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.9F, 0.9F));
  }

  @ConfigDescription("A creature hurled toward your iron golem is caught and slammed by it, counting toward your combo.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the golem's attack the slam deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] slamShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks from your golem the thrown creature must pass to be caught.", impact = "Higher values catch wider throws.")
    double catchRadius = 2.5D;
    @ConfigDoc(value = "Attack used when the golem's attack cannot be read.", impact = "Match it to an iron golem's attack.")
    double fallbackAttack = 15D;
    @ConfigDoc(value = "Upward speed of the slam.", impact = "Higher values toss the creature higher.")
    double slamLift = 0.6D;
    @ConfigDoc(value = "Longest a thrown creature is watched, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 40;
    @ConfigDoc(value = "Ticks the golem holds a caught creature aloft before the slam.", impact = "Higher values hold it longer.")
    int catchTicks = 12;
    @ConfigDoc(value = "Heaviest creature the golem can catch.", impact = "Higher values let it catch bigger creatures.")
    double maxCatchMass = 4D;
    @ConfigDoc(value = "Downward speed of the slam after a catch.", impact = "Higher values slam harder.")
    double slamDrop = 0.8D;
  }
}
