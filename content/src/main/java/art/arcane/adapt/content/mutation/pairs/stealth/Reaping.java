package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stealth leading Herbalism, third ability: an unseen hit with a hoe lands like the same tier of sword, and when it is a
 * Death Mark execution the swing reaps the unaware creatures beside it too.
 */
public final class Reaping extends PairAbility<Reaping.Config> {
  static final Id CUE = StealthDeclarations.cue("reaping");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final double CHEST = 1D;

  private Subscription outcomes = Subscription.NONE;

  public Reaping(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_hoe"));
    requires(DeathMark.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, byLevel(c.reapCountByLevel, level), 1);
    statLore(v, Format.f(c.reapRadius, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    outcomes = DeathMark.onOutcome(this::judged);
  }

  @Override
  public void unregister() {
    outcomes.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** An unseen hoe hit deals what the same tier of sword would, plus the hoe's own Sharpness. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isHoe);
    if (combat == null || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    double sword = swordDamage(combat.mainHand());
    if (sword <= 0D) {
      return;
    }
    double blow = sword + sharpness(combat.mainHand());
    if (blow > e.damage()) {
      e.setDamage(blow);
    }
  }

  /** Death Mark's verdict on a hit: an execution with a hoe in hand reaps. */
  private void judged(PlayerRef player, LivingRef struck, DeathMark.Outcome outcome, EntityDamageByEntityEvent hit) {
    if (outcome != DeathMark.Outcome.EXECUTED || getActiveLevel(player) <= 0
        || !ItemKinds.isHoe(player.inventory().mainHand())) {
      return;
    }
    fire(player, struck, struck.location(), false, struck);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef struck = context(LivingRef.class);
    PlayerRef player = use.player();
    if (struck == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int budget = byLevel(c.reapCountByLevel, use.level());
    List<MobRef> reaped = new ArrayList<>();
    for (MobRef mob : candidates(player, struck, c.reapRadius)) {
      if (reaped.size() >= budget) {
        break;
      }
      if (reapable(player, mob) && StealthExecution.execute(player, mob, StealthExecution.cap(player, mob), true, false,
          null)) {
        reaped.add(mob);
      }
    }
    cue(player, struck, reaped);
    addStat(player, "stealth.reaping.reaped", reaped.size());
    return Outcome.QUIET;
  }

  private boolean reapable(PlayerRef player, MobRef mob) {
    return !mob.isDead() && !TargetRules.claimed(mob) && StealthExecution.isExecutable(player, mob)
        && TargetRules.harmable(this, player, mob) && !isProtectedFriendly(player, mob)
        && StealthKit.unseenBy(player, mob);
  }

  private static List<MobRef> candidates(PlayerRef player, LivingRef struck, double radius) {
    Loc center = struck.location();
    List<MobRef> near = new ArrayList<>();
    for (EntityRef entity : StealthCore.nearbyEntities(center, radius, (EntityRef found) -> found instanceof MobRef)) {
      if (!entity.uuid().equals(struck.uuid()) && !entity.uuid().equals(player.uuid())) {
        near.add((MobRef) entity);
      }
    }
    near.sort(Comparator.comparingDouble((MobRef mob) -> mob.location().distanceSquared(center)));
    return near;
  }

  /** The damage of the sword of the hoe's own material, from the config table; 0 for a material it does not list. */
  private double swordDamage(ItemRef hoe) {
    String path = hoe.type().path();
    String tier = path.substring(0, Math.max(0, path.length() - "_hoe".length()));
    return getConfig().swordDamageByTier.getOrDefault(tier, 0D);
  }

  /** Vanilla's extra damage from Sharpness. */
  private double sharpness(ItemRef hoe) {
    int level = hoe.enchantmentLevel(SHARPNESS);
    Config c = getConfig();
    return level > 0 ? c.sharpnessBase + c.sharpnessPerLevel * level : 0D;
  }

  private void cue(PlayerRef player, LivingRef struck, List<MobRef> reaped) {
    Vec3 from = player.location().add(0D, CHEST, 0D).position();
    puff(player, struck, from, true);
    for (MobRef mob : reaped) {
      puff(player, mob, from, false);
    }
  }

  private void puff(PlayerRef player, LivingRef victim, Vec3 from, boolean primary) {
    Loc at = victim.location().add(0D, victim.height() * 0.5D, 0D);
    cue(at, new FxCue(CUE, FxArgs.builder().vector("from", from).flag("primary", primary).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 5, 0D, 0D, 0D, 0.3D, 0D);
          if (primary) {
            fx.particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D);
            fx.chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 0.9F, Sounds.BLOCK_GRASS_BREAK, 0.7F, 0.8F);
          }
        });
  }

  @ConfigDescription("An unseen hoe hit strikes like the same tier of sword, and a Death Mark execution with it reaps unaware creatures beside the victim.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most other creatures one execution reaps at levels 1, 2 and 3.", impact = "Higher values clear bigger groups at once.")
    int[] reapCountByLevel = {1, 2, 3};
    @ConfigDoc(value = "How far from the struck creature a creature can be and still be reaped, in blocks.", impact = "Higher values reach farther into a crowd.")
    double reapRadius = 3D;
    @ConfigDoc(value = "The attack damage of the sword of each hoe material an unseen hoe hit is raised to, keyed by material name.", impact = "Higher values make unseen hoe hits hit harder; a material left out gets no raise.")
    Map<String, Double> swordDamageByTier = swordDamages();
    @ConfigDoc(value = "Damage of a Sharpness enchantment before its per level part.", impact = "Higher values make Sharpness on the hoe count for more.")
    double sharpnessBase = 0.5D;
    @ConfigDoc(value = "Extra damage per level of Sharpness on the hoe.", impact = "Higher values make each Sharpness level count for more.")
    double sharpnessPerLevel = 0.5D;

    private static Map<String, Double> swordDamages() {
      Map<String, Double> damages = new LinkedHashMap<>();
      damages.put("wooden", 4D);
      damages.put("golden", 4D);
      damages.put("stone", 5D);
      damages.put("copper", 5D);
      damages.put("iron", 6D);
      damages.put("diamond", 7D);
      damages.put("netherite", 8D);
      return damages;
    }
  }
}
