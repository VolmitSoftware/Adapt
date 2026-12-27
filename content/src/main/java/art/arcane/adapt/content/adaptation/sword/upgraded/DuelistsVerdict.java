package art.arcane.adapt.content.adaptation.sword.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordStrikes;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Function;


/**
 * Awakened Blade, built on Duelist's Focus and Executioner's Edge. Against exactly one engaged foe you deal more and
 * take less on any sword. A sword named at an anvil is awakened for its namer; natural kills with it bank toward three
 * techniques on that sword only (Riposte, Lunge, Verdict) and a capped flat damage bonus. Awakening another sword puts
 * the previous one to sleep.
 */
public class DuelistsVerdict extends SkillUpgrade<DuelistsVerdict.Config> {
  public static final Id ID = Id.adapt("swords/upgrade/duelists_verdict");

  private static final DataKey<UUID> OWNER_KEY = DataKey.adapt("awakened_blade_owner", DataCodecs.UUID_STRING);
  private static final DataKey<Long> AWAKENED_AT_KEY = DataKey.adapt("awakened_blade_at", DataCodecs.LONG);
  private static final DataKey<Integer> KILLS_KEY = DataKey.adapt("awakened_blade_kills", DataCodecs.INT);
  private static final DataKey<String> LORE_KEY = DataKey.adapt("awakened_blade_lore", DataCodecs.STRING);
  private static final String CURRENT_BLADE = "awakenedBladeAt";
  private static final String LAST_AWAKENING = "awakenedBladeIssued";
  private static final double VANILLA_CRIT = 1.5D;
  private static final KernelGrants GAP_CLOSER = new KernelGrants(SwordsDeclarations.KERNEL_VERDICT);

  private final Map<UUID, Long> riposteUntil = playerState();
  private final Map<UUID, Duel> duels = playerState();
  private static final List<EngagementRule> ENGAGEMENT_RULES = new CopyOnWriteArrayList<>();
  private static final List<BiPredicate<PlayerRef, LivingRef>> DUEL_OVERRIDES = new CopyOnWriteArrayList<>();
  private static final List<Function<PlayerRef, @Nullable UUID>> FORCED_FOES = new CopyOnWriteArrayList<>();
  private final Cooldowns lungeCooldowns = cooldowns();

  public DuelistsVerdict() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("diamond_sword"));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getBonusDamage(level), 0), 1);
    statLore(v, Format.pc(getDamageReduction(level), 0), 2);
    statLore(v, Format.pc(getFinishingBonus(level), 0), 3);
    statLore(v, "+" + Format.f(getBladeBonusCap(level), 1), 4);
    statLore(v, getConfig().riposteKills + " / " + getConfig().lungeKills + " / " + getConfig().verdictKills, 5);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareAnvilEvent e) {
    PlayerRef p = e.player();
    String rename = e.renameText();
    ItemRef result = e.result();
    if (p == null || rename == null || rename.isBlank() || result == null || !ItemKinds.isSword(result) || getActiveLevel(p) <= 0) {
      return;
    }

    DataHolder data = result.data();
    if (!p.uuid().equals(data.get(OWNER_KEY))) {
      data.set(OWNER_KEY, p.uuid());
      data.set(KILLS_KEY, 0);
    }
    long awakenedAt = Math.max(System.currentTimeMillis(), getStorageLong(p, LAST_AWAKENING, 0L) + 1L);
    setStorage(p, LAST_AWAKENING, awakenedAt);
    data.set(AWAKENED_AT_KEY, awakenedAt);
    applyBladeLore(result);
    e.setResult(result);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef p = e.killer();
    LivingRef victim = e.entity();
    if (p == null || victim instanceof PlayerRef || e.directDamager() != p || GolemKillCredit.isGolemKill(victim) || Mutations.farmed(p, victim)) {
      return;
    }

    AdaptApi.scheduler().runEntity(p, () -> bankKill(p));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e);
    if (combat != null && SwordStrikes.countsAsSword(combat.attacker(), combat.weapon())) {
      strike(e, combat);
    }

    if (e.entity() instanceof PlayerRef victim) {
      defend(e, victim);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (!p.isSprinting() || SwordsLungeStrike.taken(p)) {
      return;
    }
    int level = getActiveLevel(p);
    ItemRef hand = p.inventory().mainHand();
    if (level <= 0 || tier(p, hand) < 2 || !lungeCooldowns.isReady(p.uuid(), (long) getConfig().lungeCooldownMillis)) {
      return;
    }

    Loc eye = p.eyeLocation();
    double attackReach = getConfig().attackReach;
    UUID self = p.uuid();
    RayHit hit = p.world().rayTraceEntityHit(eye.position(), eye.direction(), attackReach + getConfig().lungeBlocks, 0.3D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(self) && !entity.has(EntityTrait.ARMOR_STAND));
    if (hit == null || !(hit.entity() instanceof LivingRef target)) {
      return;
    }
    double distance = eye.position().distance(hit.position());
    boolean allowed = target instanceof PlayerRef ? canPVP(p, target.location()) : canPVE(p, target);
    if (distance <= attackReach || !allowed || isProtectedFriendly(p, target)) {
      return;
    }

    lungeCooldowns.mark(p.uuid(), (long) getConfig().lungeCooldownMillis);
    double surge = Math.min(getConfig().lungeMaxSurge, (distance - getConfig().lungeStopShort) * getConfig().lungeSurgePerBlock);
    SwordsLungeStrike.surge(p, surge, getConfig().lungeVerticalBoost, GAP_CLOSER);
    if (!GAP_CLOSER.granted(p)) {
      cue(p.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_VERDICT_LUNGE,
              FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter emitter) -> emitter
              .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
              .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.5F, 1.4F));
    }
    addStat(p, "swords.duelists-verdict.lunges", 1);
    cue(p, MutationCue.FIGHT);
  }

  private void strike(EntityDamageByEntityEvent e, MeleeContext combat) {
    PlayerRef attacker = combat.attacker();
    LivingRef target = combat.target();
    int level = combat.level();
    double multiplier = 1D;
    if (dueling(attacker, target)) {
      multiplier += getBonusDamage(level) + ruleBonus(attacker);
      if (finishing(target)) {
        multiplier += getFinishingBonus(level);
      }
      xpOn(attacker, target, getConfig().xpPerFocusedHit);
      addStat(attacker, "swords.duelists-verdict.focused-hits", 1);
    }

    ItemRef hand = combat.weapon();
    int tier = tier(attacker, hand);
    double flat = 0D;
    if (tier >= 0) {
      flat = Math.max(0D, getBladeBonus(level, kills(hand)) - SwordsHeirloomEdge.bankedBonus(hand));
      long now = System.currentTimeMillis();
      if (tier >= 1 && riposteUntil.getOrDefault(attacker.uuid(), 0L) >= now) {
        riposteUntil.remove(attacker.uuid());
        if (!e.isCritical()) {
          multiplier *= VANILLA_CRIT;
        }
        addStat(attacker, "swords.duelists-verdict.ripostes", 1);
      }
    }

    double damage = (e.damage() * multiplier) + flat;
    if (tier >= 3 && verdictApplies(target)) {
      damage = Math.max(damage, target.health() + target.absorption() + 1D);
      e.setIgnoreReductions(true);
      addStat(attacker, "swords.duelists-verdict.verdicts", 1);
      cue(target.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_VERDICT_STRIKE, FxArgs.builder()
              .vector("direction", attacker.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
          (FxEmitter emitter) -> emitter
              .particle(Particles.CRIT, 12, 0, 0, 0, 0.3D, 0.1D)
              .sound(Sounds.BLOCK_ANVIL_LAND, 0.3F, 1.6F));
    }
    if (damage != e.damage()) {
      e.setDamage(damage);
      cue(attacker, MutationCue.FIGHT);
    }
  }

  private void defend(EntityDamageByEntityEvent e, PlayerRef victim) {
    int level = getActiveLevel(victim);
    ItemRef hand = victim.inventory().mainHand();
    if (level <= 0 || !SwordStrikes.countsAsSword(victim, hand)) {
      return;
    }

    if (SwordsRiposteWindow.shieldBlocking(victim) && tier(victim, hand) >= 1 && !keptRiposteArms(victim)) {
      riposteUntil.put(victim.uuid(), System.currentTimeMillis() + (long) getConfig().riposteWindowMillis);
      fx(victim.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, victim).sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.5F);
    }
    LivingRef foe = e.causingEntity() instanceof LivingRef causing ? causing
        : e.damager() instanceof LivingRef damager ? damager : null;
    if (dueling(victim, foe)) {
      e.setDamage(Math.max(0D, e.damage() * (1D - getDamageReduction(level))));
    }
  }

  /**
   * The one foe the player duels now: a duel started by {@link #startDuel} while it lasts and the foe lives, else the
   * single monster or player engaged within the duel radius; null when there is none or more than one.
   */
  public @Nullable LivingRef duelTarget(PlayerRef p) {
    UUID forced = forcedFoe(p);
    if (forced != null && AdaptApi.platform().host().entity(forced) instanceof LivingRef foe && foe.isValid() && !foe.isDead()) {
      return foe;
    }
    Duel duel = duels.get(p.uuid());
    if (duel != null && duel.until() > System.currentTimeMillis()
        && AdaptApi.platform().host().entity(duel.foe()) instanceof LivingRef foe && foe.isValid() && !foe.isDead()) {
      return foe;
    }
    LivingRef sole = null;
    double radius = getConfig().engageRadius;
    for (EntityRef entity : p.nearbyEntities(radius, radius, radius)) {
      boolean engaged = entity.has(EntityTrait.MONSTER)
          || (entity instanceof PlayerRef other && other.gameMode() != GameMode.SPECTATOR);
      if (entity.uuid().equals(p.uuid()) || !engaged) {
        continue;
      }
      if (sole != null || !(entity instanceof LivingRef living)) {
        return null;
      }
      sole = living;
    }
    return sole;
  }

  /**
   * Decides a duel before Duelist's Verdict counts engaged foes: the first rule that answers non-null wins, and every
   * rule's bonus share is added to the duel bonus while the player duels.
   */
  public static Subscription engagementRule(EngagementRule rule) {
    ENGAGEMENT_RULES.add(rule);
    return () -> ENGAGEMENT_RULES.remove(rule);
  }

  public interface EngagementRule {
    @Nullable Boolean applies(PlayerRef player, LivingRef target);

    double bonusShare(PlayerRef player);
  }

  /**
   * Treats the fight with a target as a duel whatever else is near while {@code duel} holds for the pair: damage and
   * finishing bonus on that target, the reduction only against hits from it.
   */
  public static Subscription duelOverride(BiPredicate<PlayerRef, LivingRef> duel) {
    DUEL_OVERRIDES.add(duel);
    return () -> DUEL_OVERRIDES.remove(duel);
  }

  /**
   * Makes Duelist's Verdict treat a player as dueling the entity {@code foe} answers for them (null for none), whatever
   * else is near: the duel bonus, the finishing bonus and the damage reduction all apply against that entity.
   */
  public static Subscription forcedFoe(Function<PlayerRef, @Nullable UUID> foe) {
    FORCED_FOES.add(foe);
    return () -> FORCED_FOES.remove(foe);
  }

  private static @Nullable UUID forcedFoe(PlayerRef p) {
    for (Function<PlayerRef, @Nullable UUID> forcer : FORCED_FOES) {
      UUID foe = forcer.apply(p);
      if (foe != null) {
        return foe;
      }
    }
    return null;
  }

  /** Counts the player and {@code target} as dueling until {@code untilMillis}; replaces a duel already started. */
  public static void startDuel(PlayerRef player, LivingRef target, long untilMillis) {
    DuelistsVerdict verdict = registered();
    if (verdict != null) {
      verdict.duels.put(player.uuid(), new Duel(target.uuid(), untilMillis));
    }
  }

  /** The player's awake blade from their inventory, or null. */
  public static @Nullable ItemRef awakened(PlayerRef player) {
    DuelistsVerdict verdict = registered();
    if (verdict == null) {
      return null;
    }
    for (int slot = 0; slot < player.inventory().size(); slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && verdict.tier(player, item) >= 0) {
        return item;
      }
    }
    return null;
  }

  private boolean dueling(PlayerRef p, @Nullable LivingRef foe) {
    if (foe != null) {
      for (EngagementRule rule : ENGAGEMENT_RULES) {
        Boolean applies = rule.applies(p, foe);
        if (applies != null) {
          return applies;
        }
      }
      if (foe.uuid().equals(forcedFoe(p))) {
        return true;
      }
      for (BiPredicate<PlayerRef, LivingRef> duel : DUEL_OVERRIDES) {
        if (duel.test(p, foe)) {
          return true;
        }
      }
      Duel duel = duels.get(p.uuid());
      if (duel != null && duel.until() > System.currentTimeMillis() && duel.foe().equals(foe.uuid())) {
        return true;
      }
    }
    return SwordDuels.countEngaged(p, getConfig().engageRadius) == 1;
  }

  private static double ruleBonus(PlayerRef p) {
    double bonus = 0D;
    for (EngagementRule rule : ENGAGEMENT_RULES) {
      bonus += Math.max(0D, rule.bonusShare(p));
    }
    return bonus;
  }

  private static @Nullable DuelistsVerdict registered() {
    return AdaptApi.content().adaptation(ID).filter(DuelistsVerdict.class::isInstance).map(DuelistsVerdict.class::cast)
        .orElse(null);
  }

  private record Duel(UUID foe, long until) {
  }

  private boolean keptRiposteArms(PlayerRef victim) {
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof SwordsRiposteWindow riposte && riposte.arms(victim)) {
        return true;
      }
    }
    return false;
  }

  private void bankKill(PlayerRef p) {
    if (!p.isOnline() || getActiveLevel(p) <= 0) {
      return;
    }

    ItemRef hand = p.inventory().mainHand();
    int before = tier(p, hand);
    if (before < 0) {
      return;
    }

    hand.data().set(KILLS_KEY, kills(hand) + 1);
    applyBladeLore(hand);
    p.inventory().setMainHand(hand);
    if (tier(p, hand) > before) {
      addStat(p, "swords.duelists-verdict.techniques", 1);
      cue(p, MutationCue.BOON);
    }
  }

  /**
   * The awakened tier of {@code item} for {@code p} (0 to 3), or -1 when it is not their awake blade. The newest blade a
   * player awakened is awake; touching a newer one puts the older to sleep.
   */
  int tier(PlayerRef p, ItemRef item) {
    if (item == null || !ItemKinds.isSword(item)) {
      return -1;
    }
    DataHolder data = item.data();
    Long awakenedAt = data.get(AWAKENED_AT_KEY);
    if (awakenedAt == null || !p.uuid().equals(data.get(OWNER_KEY))) {
      return -1;
    }
    long current = getStorageLong(p, CURRENT_BLADE, 0L);
    if (awakenedAt > current) {
      setStorage(p, CURRENT_BLADE, awakenedAt);
    } else if (awakenedAt < current) {
      return -1;
    }

    int kills = kills(item);
    return kills >= getConfig().verdictKills ? 3 : kills >= getConfig().lungeKills ? 2 : kills >= getConfig().riposteKills ? 1 : 0;
  }

  private static int kills(ItemRef item) {
    return item.data().getOrDefault(KILLS_KEY, 0);
  }

  @Override
  public void unregister() {
    GAP_CLOSER.close();
    super.unregister();
  }

  private void applyBladeLore(ItemRef item) {
    int kills = kills(item);
    int tier = kills >= getConfig().verdictKills ? 3 : kills >= getConfig().lungeKills ? 2 : kills >= getConfig().riposteKills ? 1 : 0;
    if (SwordsDeclarations.AWAKENED.write(item, new SwordsDeclarations.Awakened(kills, tier))) {
      if (!ItemVariants.shows(item, ItemVariants.BLAZE_HEIRLOOM)) {
        ItemVariants.apply(item, ItemVariants.AWAKENED);
      }
      return;
    }
    SwordBladeLore.replace(item, LORE_KEY, null,
        TextFormat.GOLD + Text.key("adapt.upgrade.swords.duelists_verdict.blade").withMarkup("kills", String.valueOf(kills(item))).resolve());
  }

  private boolean verdictApplies(LivingRef target) {
    return !(target instanceof PlayerRef) && !target.has(EntityTrait.BOSS)
        && target.health() / Math.max(1.0E-6D, SwordDuels.maxHealth(target)) < getConfig().verdictThreshold;
  }

  public boolean finishing(LivingRef target) {
    double maxHealth = SwordDuels.maxHealth(target);
    return maxHealth > 0 && target.health() / maxHealth <= getConfig().finishingThreshold;
  }

  public double getBonusDamage(int level) {
    return getConfig().bonusDamageBase + (level * getConfig().bonusDamagePerLevel);
  }

  public double getDamageReduction(int level) {
    return Math.min(getConfig().maxReduction, getConfig().reductionBase + (level * getConfig().reductionPerLevel));
  }

  public double getFinishingBonus(int level) {
    return getConfig().finishingBonusBase + (level * getConfig().finishingBonusPerLevel);
  }

  double getBladeBonusCap(int level) {
    return level * getConfig().bladeBonusCapPerLevel;
  }

  double getBladeBonus(int level, int kills) {
    return Math.min(getBladeBonusCap(level), kills * getConfig().bladeBonusPerKill);
  }

  @ConfigDescription("Duel bonus on any sword; a named sword wakes Riposte, Lunge and Verdict through natural kills.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Radius in blocks used to count engaged foes.", impact = "Higher values count foes from farther away when deciding if you are in a duel.")
    double engageRadius = 7;
    @ConfigDoc(value = "Duel bonus damage before level scaling.", impact = "Higher values raise damage in every duel.")
    double bonusDamageBase = 0.15;
    @ConfigDoc(value = "Duel bonus damage added per level.", impact = "Higher values reward higher levels more.")
    double bonusDamagePerLevel = 0.10;
    @ConfigDoc(value = "Damage reduction in a duel before level scaling.", impact = "Higher values make you harder to kill one on one.")
    double reductionBase = 0.10;
    @ConfigDoc(value = "Damage reduction added per level.", impact = "Higher values reward higher levels more.")
    double reductionPerLevel = 0.07;
    @ConfigDoc(value = "Highest damage reduction at any level.", impact = "Caps the reduction.")
    double maxReduction = 0.40;
    @ConfigDoc(value = "Health fraction at or under which the finishing bonus applies.", impact = "Higher values let the bonus start earlier in the fight.")
    double finishingThreshold = 0.30;
    @ConfigDoc(value = "Finishing bonus before level scaling.", impact = "Higher values make finishing blows hit harder.")
    double finishingBonusBase = 0.20;
    @ConfigDoc(value = "Finishing bonus added per level.", impact = "Higher values reward higher levels more.")
    double finishingBonusPerLevel = 0.15;
    @ConfigDoc(value = "Skill XP for each hit landed in a duel.", impact = "Higher values reward dueling.")
    double xpPerFocusedHit = 4;
    @ConfigDoc(value = "Natural kills with the awakened sword that wake Riposte.", impact = "Lower values wake the first technique sooner.")
    int riposteKills = 100;
    @ConfigDoc(value = "Natural kills with the awakened sword that wake Lunge.", impact = "Lower values wake the second technique sooner.")
    int lungeKills = 300;
    @ConfigDoc(value = "Natural kills with the awakened sword that wake Verdict.", impact = "Lower values wake the third technique sooner.")
    int verdictKills = 800;
    @ConfigDoc(value = "Flat damage the awakened sword banks per natural kill.", impact = "Higher values reach the cap with fewer kills.")
    double bladeBonusPerKill = 0.01;
    @ConfigDoc(value = "Most flat damage the awakened sword can bank, per level.", impact = "Higher values raise the cap at every level.")
    double bladeBonusCapPerLevel = 1.0;
    @ConfigDoc(value = "How long a shield block keeps the guaranteed critical ready, in milliseconds.", impact = "Higher values give more time to answer a block.")
    double riposteWindowMillis = 1500;
    @ConfigDoc(value = "Your normal attack reach in blocks; Lunge only fires on targets beyond it.", impact = "Higher values stop the lunge from firing on targets you could already hit.")
    double attackReach = 3.0;
    @ConfigDoc(value = "Extra blocks Lunge closes past your reach.", impact = "Higher values let you lunge at farther targets.")
    double lungeBlocks = 4.0;
    @ConfigDoc(value = "Forward push per block of distance to the target.", impact = "Higher values carry you farther per block.")
    double lungeSurgePerBlock = 0.3;
    @ConfigDoc(value = "Blocks short of the target the lunge aims to stop.", impact = "Higher values land you farther from the target.")
    double lungeStopShort = 1.5;
    @ConfigDoc(value = "Hard cap on the lunge push.", impact = "Lower values keep the lunge shorter.")
    double lungeMaxSurge = 1.6;
    @ConfigDoc(value = "Upward hop added to the lunge.", impact = "Higher values lift you more so the lunge clears ground friction.")
    double lungeVerticalBoost = 0.2;
    @ConfigDoc(value = "Time between two lunges, in milliseconds.", impact = "Lower values allow more frequent lunges.")
    double lungeCooldownMillis = 3000;
    @ConfigDoc(value = "Health fraction under which a hit from the awakened sword ends a non-boss mob.", impact = "Higher values let Verdict end fights earlier.")
    double verdictThreshold = 0.30;
  }
}
