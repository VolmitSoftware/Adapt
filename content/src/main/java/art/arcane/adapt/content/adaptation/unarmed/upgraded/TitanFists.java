package art.arcane.adapt.content.adaptation.unarmed.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedBatteringCharge;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFists;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHands;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGlassCannon;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPreferences;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedStrike;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * Unarmed Power, Iron Fists and Glass Cannon fused at full strength: a punch takes all three originals' maxed bonuses,
 * Power's and Glass Cannon's added together on the fist as in {@link UnarmedStrike}, then a per-level share on top. A sprint punch shoves the target through the soft blocks behind it and
 * knocks a raised shield down.
 */
public class TitanFists extends SkillUpgrade<TitanFists.Config> {
  public static final Id ID = Id.adapt("unarmed/upgrade/titan_fists");

  private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
      EquipmentSlot.LEGS, EquipmentSlot.FEET);
  /** The vanilla armor curve without toughness, as SimpleComponent#getArmorValue reads it. */
  private static final double MAX_ARMOR_POINTS = 20D;
  private static final double SHARE_PER_ARMOR_POINT = 0.04D;
  private static final Set<BiPredicate<PlayerRef, EquipmentSlot>> ARMOR_EXEMPTIONS = ConcurrentHashMap.newKeySet();
  private static final Set<PunchListener> PUNCH_LISTENERS = ConcurrentHashMap.newKeySet();
  private final Cooldowns sprintCooldown = cooldowns();

  /** Told when a sprint punch lands, before it shoves the target through soft blocks. */
  @FunctionalInterface
  public interface PunchListener {
    /** Returning true takes the shove over: the punch breaks no blocks and pushes nothing itself. */
    boolean punched(PlayerRef player, LivingRef target, Vec3 direction, int level);
  }

  public TitanFists() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_ingot"));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, UnarmedPreferences.COMBAT, UnarmedPreferences.BREAKING);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(damage(1D, 0D, level), 1), 1);
    statLore(v, Format.f((getConfig().powerMultiplier + getConfig().nakedFactor - 1D) * boost(level), 2), 2);
    statLore(v, Format.f((getConfig().flatBonus + getConfig().ironBonus) * boost(level), 2), 3);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getSprintCooldownMillis(level), 1), 4);
    statLore(v, getConfig().sprintBlocksBroken, 5);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (!UnarmedHands.bare(p)
        || !preferenceEnabled(p, UnarmedPreferences.COMBAT)) {
      return;
    }

    int level = attack.level();
    double fist = UnarmedStrike.fist(e, p);
    double glass = UnarmedGlassCannon.hit(this, p, e.entity(), fist, armor(p), getConfig().nakedFactor,
        getConfig().flatBonus);
    e.setDamage(e.damage() - fist + strike(fist, glass, level));
    xpOn(p, e.entity(), getConfig().xpPerHit);
    addStat(p, "unarmed.titan-fists.hits", 1);
    boolean sprinted = UnarmedSuckerPunch.isSuckerPunch(p, e.entity()) && p.vehicle() == null
        && sprintPunch(p, e.entity(), level, false, true);
    if (!sprinted) {
      cue(p, MutationCue.FIGHT);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef p = e.player();
    if (!preferenceEnabled(p, UnarmedPreferences.BREAKING) || ItemKinds.isItem(p.inventory().mainHand())) {
      return;
    }

    BlockRef block = e.block();
    if (!UnarmedFists.isSoftBlock(block, getConfig().softBlockMaxHardness)
        || resolveInteractContext(p, block.location()) == null) {
      return;
    }

    e.setInstaBreak(true);
    xpOn(p, block, getConfig().xpPerSoftBlock);
    cue(p, MutationCue.WORK);
  }

  /**
   * The sprint punch on {@code target}: break-through, knockback and shield lock. {@code ignoreCooldown} skips its
   * cooldown and hunger; {@code shieldLock} false leaves a blocking player's shield up. False without this upgrade.
   */
  public boolean sprintPunch(PlayerRef p, LivingRef target, boolean ignoreCooldown, boolean shieldLock) {
    int level = getActiveLevel(p);
    return level > 0 && canDamageTarget(p, target) && sprintPunch(p, target, level, ignoreCooldown, shieldLock);
  }

  private boolean sprintPunch(PlayerRef p, EntityRef target, int level, boolean ignoreCooldown, boolean shieldLock) {
    long cooldownMillis = getSprintCooldownMillis(level);
    if (!ignoreCooldown && !sprintCooldown.isReady(p.uuid(), cooldownMillis)) {
      return false;
    }
    int hunger = getConfig().sprintHunger;
    if (!ignoreCooldown && !payHungerCost(p, "sprint-punch", hunger, () -> {
      if (p.foodLevel() < hunger) {
        return false;
      }
      p.setFoodLevel(p.foodLevel() - hunger);
      return true;
    })) {
      return false;
    }

    if (!ignoreCooldown) {
      sprintCooldown.mark(p.uuid(), cooldownMillis);
      HudStatus.cooldown(p, this, cooldownMillis);
    }
    if (!takenOver(p, target, level)) {
      breakThrough(p, target);
      UnarmedBatteringCharge.shove(p, target, getConfig().sprintKnockback);
      if (target instanceof LivingRef shoved) {
        UnarmedHolds.shoved(p, shoved);
      }
    }
    if (shieldLock && target instanceof PlayerRef blocker && blocker.isBlocking()) {
      blocker.setCooldown(BlockingShields.SHIELD,
          Math.max(blocker.cooldownTicks(BlockingShields.SHIELD), getConfig().shieldLockTicks));
      fx(blocker, FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ITEM_SHIELD_BREAK, 0.9F, 0.8F);
      UnarmedFx.layer(blocker, UnarmedSuckerPunch.SHIELD_CRACK, 1, null, getConfig().shieldLockTicks, null);
    }
    cue(target.location().add(0D, 0.8D, 0D), new FxCue(UnarmedDeclarations.cue("titan_burst"), FxArgs.builder()
        .vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0.05D, 0.0D)
            .particle(Particles.CLOUD, 10, 0D, 0D, 0D, 0.25D, 0.05D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.7F, 0.7F));
    addStat(p, "unarmed.titan-fists.sprint-punches", 1);
    cue(p, MutationCue.BOON);
    return true;
  }

  private static boolean takenOver(PlayerRef p, EntityRef target, int level) {
    if (!(target instanceof LivingRef living)) {
      return false;
    }
    Vec3 direction = p.location().direction();
    boolean taken = false;
    for (PunchListener listener : PUNCH_LISTENERS) {
      taken |= listener.punched(p, living, direction, level);
    }
    return taken;
  }

  /** Told on each landed sprint punch before its shove. */
  public static Subscription onSprintPunch(PunchListener listener) {
    PUNCH_LISTENERS.add(listener);
    return () -> PUNCH_LISTENERS.remove(listener);
  }

  /** Worn pieces an exemption accepts stop counting as armor for Titan Fists' Glass Cannon share. */
  public static Subscription exemptArmor(BiPredicate<PlayerRef, EquipmentSlot> exempt) {
    ARMOR_EXEMPTIONS.add(exempt);
    return () -> ARMOR_EXEMPTIONS.remove(exempt);
  }

  /** The armor share Glass Cannon reads, without the pieces an exemption accepts; never more than all worn armor. */
  public double armor(PlayerRef p) {
    double worn = getArmorValue(p);
    if (ARMOR_EXEMPTIONS.isEmpty() || worn <= 0D) {
      return worn;
    }
    double points = 0D;
    boolean exempted = false;
    for (EquipmentSlot slot : ARMOR_SLOTS) {
      ItemRef item = p.inventory().armor(slot);
      if (item == null || item.isEmpty()) {
        continue;
      }
      if (exempt(p, slot)) {
        exempted = true;
      } else {
        points += Armor.points(item, slot);
      }
    }
    return exempted ? Math.min(worn, Math.min(points, MAX_ARMOR_POINTS) * SHARE_PER_ARMOR_POINT) : worn;
  }

  private static boolean exempt(PlayerRef p, EquipmentSlot slot) {
    for (BiPredicate<PlayerRef, EquipmentSlot> exemption : ARMOR_EXEMPTIONS) {
      if (exemption.test(p, slot)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Lands one hit on {@code target} as a Titan Fists punch: its damage for the player's fist and worn armor, and a
   * punch's knockback. False without this upgrade or when the target may not be hurt.
   */
  public boolean titanHit(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    if (level <= 0 || !canDamageTarget(player, target)) {
      return false;
    }
    AbilityDamage.deal(target, damage(player.attributeValue(Attributes.ATTACK_DAMAGE), armor(player), level), player);
    UnarmedBatteringCharge.shove(player, target, getConfig().titanHitKnockback);
    return true;
  }

  /** The damage of one punch by the player's bare fist and worn armor at their level; 0 without this upgrade. */
  public double punchDamage(PlayerRef player) {
    int level = getActiveLevel(player);
    double fist = player.attributeBase(Attributes.ATTACK_DAMAGE);
    return level <= 0 || Double.isNaN(fist) ? 0D : damage(fist, armor(player), level);
  }

  /** Breaks the soft blocks behind the target along the shove, feet and head height, so it is carried through them. */
  private void breakThrough(PlayerRef p, EntityRef target) {
    int most = getConfig().sprintBlocksBroken;
    Vec3 facing = p.location().direction();
    Loc at = target.location();
    Vec3 push = new Vec3(facing.x(), 0D, facing.z());
    if (most <= 0 || push.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 step = push.normalize();
    List<BlockRef> blocks = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    for (int distance = 1; distance <= getConfig().sprintReach && blocks.size() < most; distance++) {
      for (int height = 0; height <= 1 && blocks.size() < most; height++) {
        BlockPos pos = at.add(step.x() * distance, height, step.z() * distance).blockPos();
        BlockRef block = at.world().blockAt(pos.x(), pos.y(), pos.z());
        if (seen.add(pos) && !block.isAir() && UnarmedFists.isSoftBlock(block, getConfig().softBlockMaxHardness)
            && !Mutations.farmed(block)) {
          blocks.add(block);
        }
      }
    }
    if (blocks.isEmpty()) {
      return;
    }
    if (UnarmedFx.breakWave(p, blocks, (BlockRef block) -> {
      if (canBlockBreak(p, block.location())) {
        block.breakNaturally(AdaptApi.platform().host().items().empty());
      }
    })) {
      return;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, p).limit(most).pace(most);
    for (BlockRef block : blocks) {
      batch.breakBlock(block, 0);
    }
    BuildBatches.start(batch.build());
  }

  public double damage(double hit, double armor, int level) {
    return strike(hit, UnarmedGlassCannon.damage(hit, armor, getConfig().nakedFactor, getConfig().flatBonus), level);
  }

  /** Power's share and what Glass Cannon added over the fist, summed on the fist, then Iron Fists and the boost. */
  private double strike(double fist, double glass, int level) {
    return ((fist * getConfig().powerMultiplier) + (glass - fist) + getConfig().ironBonus) * boost(level);
  }

  double boost(int level) {
    return 1D + (Math.max(0, level) * getConfig().bonusPerLevel);
  }

  long getSprintCooldownMillis(int level) {
    return (long) Math.max(1000D, getConfig().sprintCooldownMillisBase - (level * getConfig().sprintCooldownMillisPerLevel));
  }

  @ConfigDescription("Fists hit like the maxed Unarmed originals and more, and a sprint punch breaks through soft blocks.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Attack damage multiplier of Unarmed Power at its top level.", impact = "Higher values make every punch hit harder.")
    double powerMultiplier = 3.57;
    @ConfigDoc(value = "Glass Cannon's no-armor damage multiplier at its top level.", impact = "Higher values reward fighting without armor.")
    double nakedFactor = 3.05;
    @ConfigDoc(value = "Glass Cannon's flat damage at its top level.", impact = "Higher values raise every punch.")
    double flatBonus = 1.75;
    @ConfigDoc(value = "Iron Fists' flat damage at its top level.", impact = "Higher values raise every punch.")
    double ironBonus = 3.0;
    @ConfigDoc(value = "Share of damage added on top of the maxed originals per level.", impact = "Higher values reward higher levels more.")
    double bonusPerLevel = 0.1;
    @ConfigDoc(value = "Hardest block that still breaks instantly by hand.", impact = "Higher values let tougher blocks break instantly.")
    double softBlockMaxHardness = 0.8;
    @ConfigDoc(value = "Sprint punch cooldown before level scaling, in milliseconds.", impact = "Higher values make sprint punches rarer.")
    double sprintCooldownMillisBase = 7000;
    @ConfigDoc(value = "Sprint punch cooldown removed per level, in milliseconds.", impact = "Higher values make higher levels punch through more often.")
    double sprintCooldownMillisPerLevel = 1000;
    @ConfigDoc(value = "Hunger points a sprint punch costs.", impact = "Higher values drain food faster; 0 removes the cost.")
    int sprintHunger = 1;
    @ConfigDoc(value = "Push of a sprint punch.", impact = "Higher values throw the target farther.")
    double sprintKnockback = 1.4;
    @ConfigDoc(value = "Push of a hit another ability lands as a Titan Fists punch.", impact = "Higher values knock the target farther.")
    double titanHitKnockback = 0.4;
    @ConfigDoc(value = "Most soft blocks a sprint punch breaks behind the target.", impact = "Higher values open bigger holes.")
    int sprintBlocksBroken = 3;
    @ConfigDoc(value = "How far behind the target a sprint punch looks for soft blocks, in blocks.", impact = "Higher values break blocks farther back.")
    int sprintReach = 3;
    @ConfigDoc(value = "How long a raised shield is knocked down by a sprint punch, in ticks.", impact = "Higher values keep the target from blocking longer.")
    int shieldLockTicks = 100;
    @ConfigDoc(value = "Skill XP for each punch.", impact = "Higher values reward fist fighting.")
    double xpPerHit = 3;
    @ConfigDoc(value = "Skill XP for each soft block broken by hand.", impact = "Higher values reward breaking blocks by hand.")
    double xpPerSoftBlock = 0.5;
  }
}
