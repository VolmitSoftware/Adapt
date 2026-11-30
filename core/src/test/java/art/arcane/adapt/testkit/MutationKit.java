package art.arcane.adapt.testkit;

import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/** Mutating, learning a mutation's abilities and landing hits, for ability and engine tests. */
public final class MutationKit {
  private final TestAdapt adapt;
  private final AdaptPlayer profile;

  public MutationKit(TestAdapt adapt, AdaptPlayer profile) {
    this.adapt = adapt;
    this.profile = profile;
  }

  public SkillRegistry registry() {
    return adapt.core().getAdaptServer().getSkillRegistry();
  }

  /** Raises both parents to level 20 and mutates them; fails the test when the merge is refused. */
  public SkillPair mutate(String lead, String partner) {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of(lead, partner)) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    SkillMutations.Result result = SkillMutations.mutate(profile.getData(), registry().getSkill(lead),
        registry().getSkill(partner), "Tester");
    if (result != SkillMutations.Result.MUTATED) {
      throw new AssertionError("Mutation " + lead + " + " + partner + " refused: " + result);
    }
    return new SkillPair(Id.parseAdapt(lead), Id.parseAdapt(partner));
  }

  public MutatedSkill mutated(String lead, String partner) {
    return registry().getMutatedSkill(new SkillPair(Id.parseAdapt(lead), Id.parseAdapt(partner)));
  }

  public MutationAdaptation adaptation(String lead, String partner, AbilitySlot ability) {
    MutationAdaptation adaptation = mutated(lead, partner).getMutationAdaptation(ability);
    if (adaptation == null) {
      throw new AssertionError("No " + ability + " ability for " + lead + " + " + partner);
    }
    return adaptation;
  }

  /** Sets the ability's level on the mutated line, as if learned. */
  public MutationAdaptation learn(String lead, String partner, AbilitySlot ability, int level) {
    MutationAdaptation adaptation = adaptation(lead, partner, ability);
    profile.getData().getSkillLine(lead).setAdaptation(adaptation, level);
    return adaptation;
  }

  public static FakeLiving zombie(FakeWorld world, double x, double y, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    return world.add(zombie);
  }

  public EntityDamageByEntityEvent hit(FakePlayer player, FakeLiving target, double damage, boolean critical) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, critical, FinalDamage.IDENTITY));
  }
}
