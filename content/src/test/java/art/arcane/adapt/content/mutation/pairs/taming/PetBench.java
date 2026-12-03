package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A {@link SignatureBench} with Taming leading {@code partner}, and the pet steps the taming ability tests repeat. */
final class PetBench {
  final SignatureBench bench;
  final FakePlayer player;
  private final String partner;
  private final AbilitySlot slot;

  PetBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner, AbilitySlot slot) {
    this(TestPlatform.builder(data).build(), partnerSkill, partner, slot);
  }

  PetBench(TestPlatform platform, Class<? extends SimpleSkill<?>> partnerSkill, String partner, AbilitySlot slot) {
    bench = new SignatureBench(platform, List.of(SkillTaming.class, partnerSkill));
    player = bench.player;
    this.partner = partner;
    this.slot = slot;
  }

  void close() {
    bench.close();
  }

  /** Mutates the pair and learns the ability at {@code level}. */
  void learn(int level) {
    bench.ability("taming", partner, slot, level);
  }

  /** Mutates the pair without learning the ability. */
  void mutateOnly() {
    bench.kit.mutate("taming", partner);
  }

  <S extends Signature<?>> S handler(Class<S> type) {
    return bench.handler("taming", partner, slot, type);
  }

  /** Sets the original adaptation {@code type} of {@code skill} to {@code level}, as if learned. */
  <A extends Adaptation<?>> A original(String skill, Class<A> type, int level) {
    A adaptation = bench.registry.getSkill(skill).getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  <A extends Adaptation<?>> A upgrade(String skill, Class<A> type, int level) {
    return bench.upgrade(skill, type, level);
  }

  /** A Beastmaster's Whistle, the tool One Mind gives. */
  ItemRef whistle() {
    OneMind mind = SkillHost.of(bench.registry.getSkill("taming")).getUpgrades().stream().filter(OneMind.class::isInstance)
        .map(OneMind.class::cast).findFirst().orElseThrow();
    @SuppressWarnings("unchecked")
    MutationTool<CustomItem.Plain> tool = (MutationTool<CustomItem.Plain>) mind.getTools().getFirst();
    return tool.create(CustomItem.Plain.INSTANCE);
  }

  PetMob wolf(double x, double z) {
    return PetMob.pet(bench.platform, player, x, z);
  }

  PetMob pet(String type, double x, double z) {
    PetMob pet = PetMob.animal(bench.platform, Id.minecraft(type), x, z);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(player.uuid());
    return pet;
  }

  PetMob animal(String type, double x, double z) {
    return PetMob.animal(bench.platform, Id.minecraft(type), x, z);
  }

  PetMob enemy(String type, double x, double z) {
    PetMob mob = PetMob.animal(bench.platform, Id.minecraft(type), x, z);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  /** Posts {@code pet}'s melee bite on {@code victim}. */
  EntityDamageByEntityEvent bite(LivingRef pet, LivingRef victim, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, pet, pet, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** Posts {@code victim}'s death by {@code pet}'s bite, with {@code drops}. */
  EntityDeathEvent kill(LivingRef victim, LivingRef pet, ItemRef... drops) {
    return bench.adapt.post(new EntityDeathEvent(victim, null, pet, pet, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(List.of(drops)), 0));
  }

  /** Posts {@code victim}'s death by {@code pet}'s bite with the owner as the killer, as the server credits a pet kill. */
  EntityDeathEvent ownerCreditedKill(LivingRef victim, LivingRef pet, ItemRef... drops) {
    if (victim instanceof PetMob mob) {
      mob.creditKillTo(player);
    }
    return bench.adapt.post(new EntityDeathEvent(victim, player, pet, pet, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(List.of(drops)), 0));
  }

  /** Posts {@code victim}'s death by the player's own hit. */
  EntityDeathEvent ownKill(LivingRef victim, ItemRef... drops) {
    if (victim instanceof PetMob mob) {
      mob.creditKillTo(player);
    }
    return bench.adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(List.of(drops)), 0));
  }
}
