package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.HurtCooldownMob;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** A TragOul pair bench with Crimson Tide's Thorns at hand and hits on the player. */
final class ThornsHitsBench {
  private static final Set<Id> TRAGOUL_CUE = Set.of(Id.minecraft("entity.player.hurt"), Id.minecraft("block.sculk.spread"),
      Id.minecraft("entity.player.hurt_sweet_berry_bush"), Id.minecraft("block.pointed_dripstone.drip_lava"));
  final SignatureBench bench;
  final String partner;

  ThornsHitsBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner) {
    List<Class<? extends SimpleSkill<?>>> skills = new ArrayList<>();
    skills.add(SkillTragOul.class);
    skills.add(partnerSkill);
    this.bench = new SignatureBench(data, skills);
    this.partner = partner;
  }

  void learn(AbilitySlot slot, int level) {
    bench.ability("tragoul", partner, slot, level);
  }

  /** Crimson Tide at {@code level}: Thorns deals 1.5 + 1.5 per level. */
  CrimsonTide tide(int level) {
    return bench.upgrade("tragoul", CrimsonTide.class, level);
  }

  FakeLiving zombie(double z) {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
  }

  /** A zombie that posts the damage a player deals it as a server does, so ability damage reaches damage handlers. */
  AbilityHitLiving postingZombie(double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, PairAbility.owned(TragoulGlobe.ID, TragoulGlobe.class),
        Id.minecraft("zombie"), new Loc(bench.world, 0.5D, SignatureBench.Y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return bench.world.add(zombie);
  }

  /** A zombie that keeps the vanilla hurt cooldown between hits. */
  HurtCooldownMob guardedZombie(double z) {
    return HurtCooldownMob.zombie(bench.world, 0.5D, SignatureBench.Y, z);
  }

  EntityDamageByEntityEvent struck(FakeLiving attacker, double damage) {
    return struck(attacker, damage, 0D);
  }

  /** A melee hit on the player, {@code blocked} of it stopped on a shield. */
  EntityDamageByEntityEvent struck(FakeLiving attacker, double damage, double blocked) {
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false,
        (double base) -> Math.max(0D, base - blocked), (double base) -> Math.min(base, blocked)));
    bench.advance(2);
    return hit;
  }

  EntityDamageByEntityEvent struckFlat(FakeLiving attacker, double damage) {
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
    bench.advance(2);
    return hit;
  }

  /** Whether the player heard TragOul's half of a pair cue. */
  boolean cued() {
    for (Id sound : bench.player.heardSounds()) {
      if (TRAGOUL_CUE.contains(sound)) {
        return true;
      }
    }
    return false;
  }

  void close() {
    bench.close();
  }
}
