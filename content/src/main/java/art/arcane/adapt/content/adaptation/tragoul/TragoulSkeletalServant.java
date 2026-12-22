/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.AbilityRefundReason;
import art.arcane.adapt.api.ability.MinionKind;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Markup;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.ServantFrame;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.minion.MinionTargeting;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.content.minion.SummonSpot;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

public class TragoulSkeletalServant extends SimpleAdaptation<TragoulSkeletalServant.Config> implements ServantPack {
  public static final Id ID = Id.adapt("tragoul/skeletal_servant");
  private static final int HARD_MAX_SERVANTS_PER_OWNER = 16;
  private static final String GOLEMANCY_SKILL = "golemancy";
  private static final int MAX_IMMEDIATE_RETARGETS = 4;
  private static final int MAX_LOCAL_TARGET_CANDIDATES = 8;
  private static final int MIN_RETARGET_INTERVAL_TICKS = 10;
  private static final long HELD_RECHECK_TICKS = 20L;
  private static final int MAX_RETARGET_SEARCHES_PER_TICK = 64;
  private static final int TARGET_ASSIGNMENT_DELAY_TICKS = 2;
  private static final int OWNER_HANDOFF_TIMEOUT_TICKS = 10;
  private static final long THREAT_REFRESH_MILLIS = 500L;
  private static final long RETARGET_BUDGET_COUNT_MASK = 0xFFFFL;
  private static final double HARD_MAX_TARGET_SEARCH_RADIUS = 24D;
  private static final DataKey<String> SERVANT_KEY = DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING);
  private static final DataKey<String> PLAGUE_OWNER_KEY = DataKey.adapt("tragoul_plague_owner", DataCodecs.STRING);
  private static final DataKey<Integer> PLAGUE_GENERATION_KEY = DataKey.adapt("tragoul_plague_generation", DataCodecs.INT);
  private static final DataKey<Long> PLAGUE_STAMP_KEY = DataKey.adapt("tragoul_plague_stamp", DataCodecs.LONG);
  private static final Id SKELETON = Id.minecraft("skeleton");
  private static final Id BONE = Id.minecraft("bone");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id POWER = Id.minecraft("power");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  public static final MinionKind MINION_KIND = new ServantMinionKind();

  private static final Id[][] HELMETS = {
      {Id.minecraft("leather_helmet"), Id.minecraft("chainmail_helmet")},
      {Id.minecraft("chainmail_helmet"), Id.minecraft("iron_helmet")},
      {Id.minecraft("iron_helmet"), Id.minecraft("diamond_helmet")}
  };
  private static final Id[][] CHESTPLATES = {
      {Id.minecraft("leather_chestplate"), Id.minecraft("chainmail_chestplate")},
      {Id.minecraft("chainmail_chestplate"), Id.minecraft("iron_chestplate")},
      {Id.minecraft("iron_chestplate"), Id.minecraft("diamond_chestplate")}
  };
  private static final Id[][] LEGGINGS = {
      {Id.minecraft("leather_leggings"), Id.minecraft("chainmail_leggings")},
      {Id.minecraft("chainmail_leggings"), Id.minecraft("iron_leggings")},
      {Id.minecraft("iron_leggings"), Id.minecraft("diamond_leggings")}
  };
  private static final Id[][] BOOTS = {
      {Id.minecraft("leather_boots"), Id.minecraft("chainmail_boots")},
      {Id.minecraft("chainmail_boots"), Id.minecraft("iron_boots")},
      {Id.minecraft("iron_boots"), Id.minecraft("diamond_boots")}
  };
  private static final Id[][] SWORDS = {
      {Id.minecraft("wooden_sword"), Id.minecraft("stone_sword")},
      {Id.minecraft("iron_sword"), Id.minecraft("iron_sword")},
      {Id.minecraft("iron_sword"), Id.minecraft("diamond_sword")}
  };
  private static final Id[][] AXES = {
      {Id.minecraft("wooden_axe"), Id.minecraft("stone_axe")},
      {Id.minecraft("stone_axe"), Id.minecraft("iron_axe")},
      {Id.minecraft("iron_axe"), Id.minecraft("diamond_axe")}
  };
  private static final Id[] BOW_POOL = {Id.minecraft("bow")};
  private static final Id[] SHIELD_POOL = {Id.minecraft("shield")};
  private static final String PERMANENT = "∞";
  private static final long REROLL_GESTURE_MILLIS = 250L;
  private static final long ENTITY_CLICK_MILLIS = 250L;
  private static final long REFUSE_MILLIS = 1000L;
  public static final String REFUSE_CAP = "adapt.tragoul.skeletal_servant.refuse_cap";
  public static final String REFUSE_BONES = "adapt.tragoul.skeletal_servant.refuse_bones";
  public static final String REFUSE_HEALTH = "adapt.tragoul.skeletal_servant.refuse_health";
  private static final Map<UUID, Long> ENTITY_CLICKS = new ConcurrentHashMap<>();
  private static final int FOLLOW_UP_DELAY_TICKS = 11;
  private static final String ROLE_HEALTH = "role-health";
  private static final String ROLE_ATTACK = "role-attack";
  private static final String ROLE_SPEED = "role-speed";
  private static final String ROLE_REACH = "role-reach";

  private static final Rgb SERVANT_BONE = new Rgb(230, 225, 205);
  private static final Map<Id, Function<PlayerRef, @Nullable ServantForm>> FORMS = new ConcurrentHashMap<>();
  private static final Map<Id, ServantListener> LISTENERS = new ConcurrentHashMap<>();
  private final Map<UUID, CopyOnWriteArrayList<MobRef>> servants = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> servantOwners = new ConcurrentHashMap<>();
  private final Map<MobRef, UUID> servantOwnersByEntity = new ConcurrentHashMap<>();
  private final Map<MobRef, UUID> servantIdsByEntity = new ConcurrentHashMap<>();
  private final Map<UUID, ServantRecord> records = new ConcurrentHashMap<>();
  private final Map<UUID, TargetRequest> latestTargetRequests = new ConcurrentHashMap<>();
  private final Set<UUID> activeTargetRequests = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> pendingLocalRetargets = new ConcurrentHashMap<>();
  private final Map<UUID, TragoulPreferences.Stance> stances = new ConcurrentHashMap<>();
  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, Integer> packCaps = playerState();
  private final AtomicLong localRetargetSequence = new AtomicLong();
  private final AtomicLong retargetBudgetState = new AtomicLong();
  private final Map<UUID, Threat> threats = new ConcurrentHashMap<>();
  private final Map<UUID, Long> servantThornsCooldowns = new ConcurrentHashMap<>();
  private final Map<UUID, Long> servantCurseCooldowns = new ConcurrentHashMap<>();
  private final Map<UUID, Long> rerolls = new ConcurrentHashMap<>();
  private final Map<UUID, Long> refusals = new ConcurrentHashMap<>();
  private volatile PerkRefs perkRefs;
  private final ServiceRegistration minionKind = Minions.register(MINION_KIND);

  public TragoulSkeletalServant() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("skeleton_skull"));
    setInterval(25000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone"))
        .key("challenge_tragoul_servant_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("skeleton_skull"))
            .key("challenge_tragoul_servant_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_tragoul_servant_50", "tragoul.skeletal-servant.servants-summoned", 50, 400);
    registerMilestone("challenge_tragoul_servant_500", "tragoul.skeletal-servant.servants-summoned", 500, 1500);
  }

  public static boolean isServant(EntityRef entity) {
    return entity.data().has(SERVANT_KEY);
  }

  public static UUID getServantOwnerId(EntityRef entity) {
    String raw = entity.data().get(SERVANT_KEY);
    if (raw == null) {
      return null;
    }
    try {
      return UUID.fromString(raw);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      UUID owner = player.uuid();
      dismissPack(owner);
      GolemancyRuntime.registry().ifPresent(registry -> registry.revokeBones(owner));
    }
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    PlayerRef owner = player.player();
    UUID id = owner.uuid();
    stances.put(id, preference(owner, TragoulPreferences.STANCE));
    if (getActiveLevel(owner) <= 0) {
      dismissPack(id);
      return;
    }
    threats.remove(id);
    latestTargetRequests.remove(id);
    CopyOnWriteArrayList<MobRef> pack = servants.get(id);
    if (pack == null) {
      return;
    }
    int level = getActiveLevel(owner);
    for (MobRef servant : pack) {
      ServantRecord record = records.get(servant.uuid());
      ServantRole role = record == null ? null : preference(owner, TragoulPreferences.slot(record.slot()));
      AdaptApi.scheduler().runEntity(servant, () -> {
        servant.setTarget(null);
        if (role != null && role != record.role() && servant.isValid() && !servant.isDead()) {
          rearm(servant, record, role, level);
        }
      });
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.REPLACE, TragoulPreferences.STANCE, TragoulPreferences.BONES,
        TragoulPreferences.SLOT_ONE, TragoulPreferences.SLOT_TWO, TragoulPreferences.SLOT_THREE, TragoulPreferences.SLOT_FOUR,
        TragoulPreferences.SLOT_FIVE);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getServantCap(level), 4);
    ServantLifetime lifetime = lifetime(level, getDurationTicks(level));
    statLore(v, lifetime.permanent() ? PERMANENT : Format.duration(lifetime.ticks() * 50D, 1), 1);
    if (lifetime.damageBonus() > 0D) {
      statLore(v, Format.pc(lifetime.damageBonus(), 0), 5);
    }
    statLore(v, TextFormat.YELLOW, "* ", getBoneCost(level), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getCooldownMillis(level), 1), 3);
    if (getConfig().healthCostEnabled && getConfig().healthCostPerMinion > 0) {
      statLore(v, TextFormat.RED, "* ", Format.f(getConfig().healthCostPerMinion, 1), 6);
    }
  }

  @Override
  public void unregister() {
    super.unregister();
    minionKind.withdraw();
  }

  /** Masterworked servants cost no maximum health: release the living pack's burden, or put it back once removed. */
  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    UUID ownerId = player.uuid();
    for (MobRef servant : servants(ownerId)) {
      if (masterworked) {
        Minions.releaseBurden(ownerId, servant);
        continue;
      }
      AdaptApi.scheduler().runEntity(servant, () -> {
        if (servant.isValid() && !servant.isDead() && ownerId.equals(servantOwnersByEntity.get(servant))
            && !masterworked(player)) {
          Minions.burden(player, servant);
        }
      });
    }
  }

  @Override
  public List<MobRef> servants(UUID owner) {
    CopyOnWriteArrayList<MobRef> pack = servants.get(owner);
    return pack == null ? List.of() : List.copyOf(pack);
  }

  @Override
  public long expiresAt(MobRef servant) {
    ServantRecord record = records.get(servant.uuid());
    return record == null ? 0L : settledExpiry(servant, record, System.currentTimeMillis());
  }

  /** The role the servant fights as; null for a servant this pack no longer tracks. */
  @Nullable ServantRole role(MobRef servant) {
    ServantRecord record = records.get(servant.uuid());
    return record == null ? null : record.role();
  }

  /**
   * True right after the player changed a servant's role by sneak-right-clicking it with a bone. The same click also
   * arrives as a use of the bone, which must not summon.
   */
  public boolean rerolledJustNow(PlayerRef player) {
    Long at = rerolls.get(player.uuid());
    return at != null && System.currentTimeMillis() - at < REROLL_GESTURE_MILLIS;
  }

  @Override
  public ServantOrder order(MobRef servant) {
    ServantRecord record = records.get(servant.uuid());
    return record == null ? ServantOrder.FREE : record.order();
  }

  @Override
  public boolean order(MobRef servant, ServantOrder order) {
    ServantRecord record = records.get(servant.uuid());
    if (record == null) {
      return false;
    }
    record.order(Objects.requireNonNull(order));
    return true;
  }

  /** A body other than the plain skeleton, and the loadout it spawns with in place of the rolled gear. */
  public record ServantForm(Id entityType, Consumer<MobRef> loadout) {
  }

  /** Told when a servant of this pack rises and when it ends, by death, lifetime, dismissal or unload. */
  public interface ServantListener {
    default void raised(PlayerRef owner, MobRef servant) {
    }

    default void ended(UUID owner, MobRef servant) {
    }
  }

  /** Picks the body a player's servants rise in; the first chooser that answers wins, null leaves the skeleton. */
  public static Subscription form(Id source, Function<PlayerRef, @Nullable ServantForm> chooser) {
    FORMS.put(source, chooser);
    return () -> FORMS.remove(source, chooser);
  }

  /** Registers raised and ended callbacks for every servant of this pack, Deathless's and pair raises included. */
  public static Subscription onServant(Id source, ServantListener listener) {
    LISTENERS.put(source, listener);
    return () -> LISTENERS.remove(source, listener);
  }

  /**
   * Sets how many slots of the owner's cap the servant takes, 0 for one that never counts, and its upkeep: 0 frees the
   * owner's maximum health from it, anything above keeps the one burden a servant costs.
   */
  public void slotWeight(MobRef servant, int slots, int upkeepParts) {
    ServantRecord record = records.get(servant.uuid());
    UUID ownerId = servantOwners.get(servant.uuid());
    if (record == null || ownerId == null) {
      return;
    }
    record.slots(Math.max(0, slots));
    if (upkeepParts <= 0) {
      Minions.releaseBurden(ownerId, servant);
    } else {
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      if (owner != null && !masterworked(owner)) {
        Minions.burden(owner, servant);
      }
    }
    showPack(ownerId);
  }

  /** For {@code ticks} the servant deals {@code damageBonus} more (0.25 is 25%) and, with {@code fireImmune}, takes no fire damage. */
  public void buff(MobRef servant, double damageBonus, boolean fireImmune, int ticks) {
    ServantRecord record = records.get(servant.uuid());
    if (record == null || ticks <= 0) {
      return;
    }
    record.buff(Math.max(0D, damageBonus), fireImmune, System.currentTimeMillis() + (ticks * 50L));
    if (fireImmune) {
      AdaptApi.scheduler().runEntity(servant, () -> servant.setFireTicks(0));
    }
  }

  /** Gives the servant another role's tricks on top of its own: a guard's front block, a berserker's follow-up, a bowman's arrows. */
  public void addRole(MobRef servant, ServantRole role) {
    ServantRecord record = records.get(servant.uuid());
    if (record != null) {
      record.addRole(Objects.requireNonNull(role));
    }
  }

  /**
   * Raises one armed servant for {@code owner} at their own level, at least 1, outside the cap: it takes no slot and
   * never refuses for a full pack. The caller counts its own extras. Call on the owner's thread.
   */
  public @Nullable MobRef raiseExtra(PlayerRef owner, Loc at, int durationTicks) {
    int level = Math.max(1, getActiveLevel(owner));
    MobRef servant = raise(owner, at, level, ServantLifetime.of(durationTicks, false, getConfig().lifetimeCeilingTicks,
        getConfig().damageBonusPerExtraTenSeconds), false, List.of());
    if (servant != null) {
      ServantRecord record = records.get(servant.uuid());
      if (record != null) {
        record.slots(0);
        showPack(owner.uuid());
      }
    }
    return servant;
  }

  /** Cap slots the owner's servants take now. */
  private int packWeight(UUID ownerId) {
    CopyOnWriteArrayList<MobRef> pack = servants.get(ownerId);
    if (pack == null) {
      return 0;
    }
    int weight = 0;
    for (MobRef servant : pack) {
      ServantRecord record = records.get(servant.uuid());
      weight += record == null ? 1 : record.slots();
    }
    return weight;
  }

  private boolean packFull(PlayerRef owner, int level) {
    UUID id = owner.uuid();
    return packWeight(id) >= getServantCap(Math.max(1, level), golemancyLevel(owner)) - ServantFrame.legion(id);
  }

  static int golemancyCapBonus(int golemancyLevel, int everyLevels, int maxBonus) {
    if (golemancyLevel <= 0 || everyLevels <= 0 || maxBonus <= 0) {
      return 0;
    }
    return Math.min(maxBonus, golemancyLevel / everyLevels);
  }

  static int servantCap(int levelCap, int golemancyBonus) {
    return Math.min(HARD_MAX_SERVANTS_PER_OWNER, levelCap + Math.max(0, golemancyBonus));
  }

  static int golemancyLevel(Skill<?> golemancy, @Nullable SkillProgress line) {
    if (golemancy == null || !golemancy.isEnabled() || line == null) {
      return 0;
    }
    return line.level();
  }

  static double golemancyDurationMultiplier(int golemancyLevel, double perLevel, double maxBonus) {
    if (golemancyLevel <= 0 || !Double.isFinite(perLevel) || !Double.isFinite(maxBonus) || perLevel <= 0D || maxBonus <= 0D) {
      return 1D;
    }
    return 1D + Math.min(maxBonus, golemancyLevel * perLevel);
  }

  static boolean isAlliedTarget(MobRef servant, LivingRef target, boolean trackedServant) {
    return trackedServant || Minions.sameOwner(servant, target);
  }

  /**
   * Whether a right-click with bones raises or rearms for this player: any click where bindings reach the server,
   * since bones have no use of their own there, and a sneaking click otherwise.
   */
  private static boolean raiseStance(PlayerRef player) {
    return BindingRoute.bound() || player.isSneaking();
  }

  /**
   * Whether this click raises a servant by hand: a main-hand right-click with bones in the air or on a block, in the
   * raise stance. A plain click on a block with its own use keeps that use, and a click that targeted a creature
   * never raises.
   */
  public static boolean raiseClick(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK
        || e.hand() != Hand.MAIN_HAND || e.item() == null || e.item().isEmpty() || !BONE.equals(e.item().type())
        || !raiseStance(p)) {
      return false;
    }
    if (BlockClicks.opensBlock(e)) {
      return false;
    }
    Long clicked = ENTITY_CLICKS.get(p.uuid());
    return clicked == null || System.currentTimeMillis() - clicked >= ENTITY_CLICK_MILLIS;
  }

  public static boolean allowsSummonInteraction(PlayerInteractEvent event) {
    if (event.useItem() == UseResult.DENY) {
      return false;
    }
    return event.action() == InteractAction.RIGHT_CLICK_AIR
        || event.action() == InteractAction.RIGHT_CLICK_BLOCK && event.useBlock() != UseResult.DENY;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (!raiseClick(e)) {
      return;
    }

    withAdaptedPlayer(p, () -> {
      if (allowsSummonInteraction(e)) {
        summon(p);
      }
    });
  }

  private void summon(PlayerRef p) {
    if (rerolledJustNow(p)) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || raisedByUpgrade(p)) {
      return;
    }

    UUID id = p.uuid();
    stances.put(id, preference(p, TragoulPreferences.STANCE));
    if (!cooldowns.isReady(id, getCooldownMillis(level))) {
      refuse(p, 0.8F, null);
      return;
    }

    CopyOnWriteArrayList<MobRef> list = servants.computeIfAbsent(id, k -> new CopyOnWriteArrayList<>());
    int golemancyLevel = golemancyLevel(p);
    int cap = getServantCap(level, golemancyLevel);
    int room = cap - ServantFrame.legion(id);
    int weight = packWeight(id);
    if (room <= 0 || (weight >= room
        && (!getConfig().replaceOldestAtCap || !preferenceEnabled(p, TragoulPreferences.REPLACE)))) {
      refuse(p, 1.2F, Text.key(REFUSE_CAP));
      return;
    }

    int boneCost = getBoneCost(level);
    boolean creative = p.gameMode() == GameMode.CREATIVE;
    int bonesNeeded = preference(p, TragoulPreferences.BONES).required(boneCost);
    if (!creative && !p.inventory().containsAtLeast(bone(1), bonesNeeded)) {
      refuse(p, 0.6F, Text.key(REFUSE_BONES).with("count", bonesNeeded));
      return;
    }
    AbilityCharge charge = creative ? null : payItemCostDeferred(p, "summon", bone(1), boneCost,
        () -> TragoulMarrow.takeBones(p, bone(1), boneCost));
    if (charge != null && !charge.allowed()) {
      refuse(p, 0.6F, null);
      return;
    }

    List<MobRef> evicted = new ArrayList<>();
    for (MobRef oldest : list) {
      if (weight < room) {
        break;
      }
      ServantRecord record = records.get(oldest.uuid());
      int slots = record == null ? 1 : record.slots();
      if (slots > 0) {
        evicted.add(oldest);
        weight -= slots;
      }
    }
    packCaps.put(id, cap);
    Loc at = ServantRise.available() ? SummonSpot.flank(p) : p.location();
    if (raise(p, at, level, lifetime(level, getDurationTicks(level, golemancyLevel)), false, evicted) == null) {
      if (charge != null) {
        refundCost(charge.activationId(), AbilityRefundReason.ACTIVATION_FAILED);
        if (!charge.defaultCostSuppressed() && boneCost > 0) {
          TragoulMarrow.giveBones(p, bone(1), boneCost);
        }
      }
      refuse(p, 0.6F, null);
      return;
    }
    if (charge != null) {
      settleCost(charge.activationId());
    }

    for (MobRef oldest : evicted) {
      list.remove(oldest);
      UUID oldestId = servantIdsByEntity.get(oldest);
      if (oldestId == null) {
        if (!AdaptApi.scheduler().runEntity(oldest, () -> removeServantOwned(id, oldest, true))) {
          Minions.releaseBurden(id, oldest);
        }
        continue;
      }
      servantOwners.remove(oldestId);
      servantOwnersByEntity.remove(oldest);
      servantIdsByEntity.remove(oldest);
      if (!AdaptApi.scheduler().runEntity(oldest, () -> removeServantOwned(id, oldest, true))) {
        forgetServant(id, oldest, oldestId);
      }
    }

    cooldowns.mark(id, getCooldownMillis(level));
    addStat(p, "tragoul.skeletal-servant.servants-summoned", 1);
    if (evicted.isEmpty()) {
      xp(p, getConfig().xpPerSummon);
    }
  }

  /** The refusal click, at most once a second so a held right-click does not repeat it every use tick. */
  private void refuse(PlayerRef p, float pitch, @Nullable Text reason) {
    long now = System.currentTimeMillis();
    Long last = refusals.get(p.uuid());
    if (last == null || now - last >= REFUSE_MILLIS) {
      refusals.put(p.uuid(), now);
      sfx(p.location(), Sounds.BLOCK_CONDUIT_DEACTIVATE, 0.8F, pitch, FxKind.FUNCTIONAL, p);
      if (reason != null) {
        HudStatus.show(p, this, reason);
      }
    }
  }

  /** An upgrade that raises servants by hand in place of this adaptation's own summon. */
  public interface HandRaiser {
    boolean raisesByHand(PlayerRef player);
  }

  private boolean raisedByUpgrade(PlayerRef p) {
    if (getSkill() == null) {
      return false;
    }
    for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
      if (upgrade instanceof HandRaiser raiser && raiser.raisesByHand(p)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Raises one servant for {@code owner} at {@code at}, armed and as strong as this adaptation at {@code level}, for
   * {@code durationTicks}, at most this adaptation's lifetime ceiling; time past the ceiling becomes extra damage. It
   * joins the owner's pack and counts toward it, takes the role of the loadout slot it fills, follows their stance and
   * drops nothing when it dies. Null when nothing rose or the pack is full. Call on the owner's thread.
   */
  public @Nullable MobRef raise(PlayerRef owner, Loc at, int level, int durationTicks) {
    return raise(owner, at, level, durationTicks, false);
  }

  /**
   * Raises one servant beside {@code owner} as a summon at their own level would, without bones, cooldown or eviction.
   * Null when they lack this adaptation or their pack is full. Call on the owner's thread.
   */
  public @Nullable MobRef raiseFree(PlayerRef owner) {
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return null;
    }
    if (packFull(owner, level)) {
      return null;
    }
    return raise(owner, owner.location(), level, lifetime(level, getDurationTicks(level, golemancyLevel(owner))), false,
        List.of());
  }

  /** As {@link #raise(PlayerRef, Loc, int, int)}; a {@code reassembled} servant gathers its bones on the spot. */
  public @Nullable MobRef raise(PlayerRef owner, Loc at, int level, int durationTicks, boolean reassembled) {
    if (packFull(owner, level)) {
      return null;
    }
    return raise(owner, at, level, ServantLifetime.of(durationTicks, false, getConfig().lifetimeCeilingTicks,
        getConfig().damageBonusPerExtraTenSeconds), reassembled, List.of());
  }

  /** Raises one servant; the {@code leaving} servants give up their loadout slots to it. */
  private @Nullable MobRef raise(PlayerRef owner, Loc at, int level, ServantLifetime lifetime, boolean reassembled,
                                 List<MobRef> leaving) {
    UUID id = owner.uuid();
    stances.put(id, preference(owner, TragoulPreferences.STANCE));
    int slot = ServantRoles.freeSlot(occupiedSlots(id, leaving));
    ServantRole role = preference(owner, TragoulPreferences.slot(slot));
    ThreadLocalRandom random = ThreadLocalRandom.current();
    Loc spot = SummonSpot.beside(owner, at);
    ServantForm form = form(owner);
    EntityRef spawned = spot.world().spawn(form == null ? SKELETON : form.entityType(), spot, (EntityRef created) -> {
      Integrations.excludeFromStacking(created);
      created.data().set(SERVANT_KEY, id.toString());
      created.setPersistent(false);
      if (created instanceof MobRef s) {
        s.setRemoveWhenFarAway(false);
        s.setBurnsInDaylight(false);
        s.setCanPickupItems(false);
        if (form == null) {
          equipServant(s, level, role, random);
        } else {
          form.loadout().accept(s);
        }
      }
    });
    if (!(spawned instanceof MobRef servant) || !servant.isValid()) {
      return null;
    }
    long now = System.currentTimeMillis();
    applyServantAttributes(servant, level, role);
    track(owner, servant, slot, role, lifetime, now);
    ServantFrame.frame().ifPresent(frame -> frame.summoned(owner, servant));
    LivingRef priorityTarget = resolvePriorityTargetOwned(id, owner, now);
    if (priorityTarget != null) {
      servant.setTarget(priorityTarget);
    }
    Loc stand = servant.location();
    ServantRise.mark(servant, id, role.ordinal());
    if (!ServantRise.rise(this, servant, stand, owner, reassembled)) {
      playSummonRitual(stand, owner);
    }
    return servant;
  }

  private static @Nullable ServantForm form(PlayerRef owner) {
    for (Function<PlayerRef, @Nullable ServantForm> chooser : FORMS.values()) {
      ServantForm form = chooser.apply(owner);
      if (form != null) {
        return form;
      }
    }
    return null;
  }

  @Override
  public boolean surrender(MobRef servant) {
    UUID ownerId = getServantOwnerId(servant);
    if (ownerId == null) {
      return false;
    }
    servant.data().remove(SERVANT_KEY);
    forgetServant(ownerId, servant, servant.uuid());
    return true;
  }

  @Override
  public void crumble(MobRef servant) {
    crumbleFx(servant);
    servant.remove();
  }

  void track(PlayerRef owner, MobRef servant, int slot, ServantRole role, ServantLifetime lifetime, long now) {
    UUID ownerId = owner.uuid();
    UUID servantId = servant.uuid();
    long expiresAt = lifetime.expiresAt(now);
    servants.computeIfAbsent(ownerId, key -> new CopyOnWriteArrayList<>()).add(servant);
    records.put(servantId, new ServantRecord(expiresAt, slot, role, lifetime.damageBonus()));
    servantOwners.put(servantId, ownerId);
    servantOwnersByEntity.put(servant, ownerId);
    servantIdsByEntity.put(servant, servantId);
    configureBurden(getConfig());
    if (!masterworked(owner)) {
      Minions.burden(owner, servant);
    }
    scheduleServantPulse(servant, ownerId);
    showPack(ownerId);
    if (!lifetime.permanent()) {
      scheduleExpiry(ownerId, servant, lifetime.ticks(), expiresAt);
    }
    for (ServantListener listener : LISTENERS.values()) {
      listener.raised(owner, servant);
    }
  }

  /** {@code dueAt} is the expiry this timer was set for; it fires again only when a hold has pushed the expiry later. */
  private void scheduleExpiry(UUID ownerId, MobRef servant, long ticks, long dueAt) {
    AdaptApi.scheduler().runEntity(servant, () -> {
      ServantRecord record = records.get(servant.uuid());
      if (record == null) {
        return;
      }
      long now = System.currentTimeMillis();
      long expiresAt = settledExpiry(servant, record, now);
      if (expiresAt == ServantPack.NEVER_EXPIRES) {
        if (ServantLifetime.held(servant)) {
          scheduleExpiry(ownerId, servant, HELD_RECHECK_TICKS, dueAt);
        }
        return;
      }
      if (expiresAt > dueAt && expiresAt > now) {
        scheduleExpiry(ownerId, servant, Math.max(1L, (expiresAt - now) / 50L), expiresAt);
        return;
      }
      removeServantOwned(ownerId, servant, true);
    }, Math.max(1L, ticks));
  }

  /** The servant's expiry with any {@link ServantLifetime#hold} applied; an ended hold is folded into the record. */
  private static long settledExpiry(MobRef servant, ServantRecord record, long now) {
    long expiresAt = ServantLifetime.settle(servant, record.expiresAt(), now);
    if (!ServantLifetime.held(servant)) {
      record.expiresAt(expiresAt);
    }
    return expiresAt;
  }

  private List<Integer> occupiedSlots(UUID ownerId, List<MobRef> leaving) {
    CopyOnWriteArrayList<MobRef> pack = servants.get(ownerId);
    if (pack == null) {
      return List.of();
    }
    List<Integer> slots = new ArrayList<>(pack.size());
    for (MobRef servant : pack) {
      if (leaving.contains(servant)) {
        continue;
      }
      ServantRecord record = records.get(servant.uuid());
      if (record != null) {
        slots.add(record.slot());
      }
    }
    return slots;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    MobRef skeleton = asServant(e.entity());
    if (skeleton == null) {
      return;
    }

    LivingRef target = e.target();
    if (target == null) {
      return;
    }

    UUID ownerId = resolveServantOwnerOwned(skeleton);
    if (ownerId == null) {
      return;
    }

    ServantOrder order = order(skeleton);
    long now = System.currentTimeMillis();
    switch (ServantPulse.gate(order, e.reason(), target, now)) {
      case COMMANDED -> {
        return;
      }
      case REFUSED -> {
        e.setCancelled(true);
        return;
      }
      case USUAL -> {
      }
    }

    TragoulPreferences.Stance stance = stances.getOrDefault(ownerId, TragoulPreferences.Stance.ASSIST);
    if (stance == TragoulPreferences.Stance.PASSIVE
        || (stance == TragoulPreferences.Stance.DEFEND && !isPriorityTarget(ownerId, target))) {
      e.setCancelled(true);
      releaseTarget(skeleton, order, now);
      return;
    }
    if (target instanceof PlayerRef player) {
      if (!isPriorityTarget(ownerId, player)) {
        e.setCancelled(true);
        if (skeleton.target() instanceof PlayerRef) {
          releaseTarget(skeleton, order, now);
        }
      }
      return;
    }

    if (isAlliedTarget(skeleton, target, isTrackedServant(target))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef victim)) {
      return;
    }

    if (hitsOwnOwner(e.damager(), victim)) {
      e.setCancelled(true);
      return;
    }

    ServantDamager servant = resolveServantDamager(e.damager());
    if (servant == null) {
      return;
    }

    UUID ownerId = servant.ownerId();
    if (victim.uuid().equals(ownerId) || (!isPriorityTarget(ownerId, victim) && !isCommandedTarget(servant.servant(), victim))) {
      e.setCancelled(true);
    }
  }

  /** Scales what servants deal by their role and lifetime bonus, and lets a guard's shield take hits from the front. */
  @Handle(priority = EventPriority.HIGH)
  public void onRoleDamage(EntityDamageByEntityEvent e) {
    if (TragoulReactiveDamage.isActive()) {
      return;
    }
    ServantDamager servant = resolveServantDamager(e.damager());
    if (servant != null) {
      ServantRecord record = records.get(servant.servant().uuid());
      if (record != null) {
        double multiplier = outgoingMultiplier(record, e.damager() instanceof ProjectileRef, getConfig());
        if (multiplier != 1D) {
          e.setDamage(e.damage() * multiplier);
        }
      }
    }

    MobRef guard = asServant(e.entity());
    ServantRecord guarded = guard == null ? null : records.get(guard.uuid());
    if (guarded == null || !guarded.has(ServantRole.GUARD)) {
      return;
    }
    double blocked = ServantRoles.profile(ServantRole.GUARD, getConfig()).frontBlockFraction();
    if (blocked > 0D && ServantRoles.inFront(guard.location(), e.damager().location())) {
      e.setDamage(e.damage() * (1D - blocked));
      shieldBlockFx(guard.location());
    }
  }

  void shieldBlockFx(Loc at) {
    fx(at.add(0, 1.0D, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, null).sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.0F);
  }

  private static double outgoingMultiplier(ServantRecord record, boolean projectile, Config config) {
    double multiplier = outgoingMultiplier(record.has(ServantRole.BOWMAN) ? ServantRole.BOWMAN : record.role(),
        record.damageBonus(), projectile, config);
    return multiplier * (1D + record.buffBonus(System.currentTimeMillis()));
  }

  /** Cancels fire damage on a servant whose buff makes it fire immune. */
  @Handle(priority = EventPriority.LOW)
  public void onServantFire(EntityDamageEvent e) {
    if (!isFire(e.cause())) {
      return;
    }
    MobRef servant = asServant(e.entity());
    ServantRecord record = servant == null ? null : records.get(servant.uuid());
    if (record != null && record.fireImmune(System.currentTimeMillis())) {
      e.setCancelled(true);
      servant.setFireTicks(0);
    }
  }

  private static boolean isFire(DamageCause cause) {
    return cause == DamageCause.FIRE || cause == DamageCause.FIRE_TICK || cause == DamageCause.LAVA
        || cause == DamageCause.HOT_FLOOR || cause == DamageCause.CAMPFIRE;
  }

  /** What a servant's hit is multiplied by: its lifetime bonus, and for a bowman's arrow, the bowman's arrow multiplier. */
  static double outgoingMultiplier(ServantRole role, double lifetimeBonus, boolean projectile, Config config) {
    double multiplier = 1D + Math.max(0D, lifetimeBonus);
    if (projectile && role == ServantRole.BOWMAN) {
      multiplier *= Math.max(0D, ServantRoles.profile(ServantRole.BOWMAN, config).arrowMultiplier());
    }
    return multiplier;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onCombatPerks(EntityDamageByEntityEvent e) {
    EntityRef entity = e.entity();
    MobRef skeleton = asServant(entity);
    if (skeleton != null) {
      UUID ownerId = resolveServantOwnerOwned(skeleton);
      if (ownerId != null) {
        handleServantHit(e, skeleton, ownerId);
        return;
      }
    }

    if (entity instanceof PlayerRef ownerCandidate) {
      handleOwnerDamaged(e, ownerCandidate);
    }

    if (!(entity instanceof LivingRef victim)) {
      return;
    }

    ServantDamager servant = resolveServantDamager(e.damager());
    if (servant != null && !servant.servant().equals(victim)) {
      handleServantDealtDamage(e, servant, victim);
    }

    handleOwnerAttack(e, victim);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDeathEvent e) {
    MobRef skeleton = asServant(e.entity());
    if (skeleton == null) {
      return;
    }

    UUID ownerId = resolveServantOwnerOwned(skeleton);
    if (ownerId == null) {
      return;
    }

    e.drops().clear();
    e.setDroppedExp(0);
    servantThornsCooldowns.remove(skeleton.uuid());
    removeServantRef(ownerId, skeleton);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent event) {
    if (event.phase() != ChunkEntitiesEvent.Phase.UNLOAD) {
      return;
    }
    for (EntityRef entity : event.entities()) {
      MobRef skeleton = asServant(entity);
      if (skeleton == null) {
        continue;
      }
      UUID ownerId = resolveServantOwnerOwned(skeleton);
      if (ownerId == null) {
        continue;
      }
      servantThornsCooldowns.remove(skeleton.uuid());
      removeServantRef(ownerId, skeleton);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onServantKill(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (!victim.has(EntityTrait.MONSTER)) {
      return;
    }

    if (victim.data().has(SERVANT_KEY)) {
      return;
    }

    LastDamage lastDamage = victim.lastDamage();
    if (lastDamage == null || !lastDamage.byEntity()) {
      return;
    }

    ServantDamager servant = resolveServantDamager(lastDamage.damager());
    if (servant == null) {
      return;
    }

    PlayerRef owner = AdaptApi.platform().host().player(servant.ownerId());
    if (owner == null) {
      return;
    }

    PerkRefs refs = perks();
    if (refs.plagueNova() != null && refs.plagueNova().getActiveLevel(owner) > 0) {
      refs.plagueNova().detonateServantKill(owner, victim);
    } else if (refs.nova() != null) {
      TragoulCorpseExplosion.detonateServantKill(refs.nova(), owner, victim);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    ENTITY_CLICKS.remove(id);
    refusals.remove(id);
    dismissPack(id);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    dismissPack(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    dismissPack(e.player().uuid());
  }

  /** Right-clicking one of your servants with a bone (sneaking where bindings do not reach) moves its loadout slot to the next role and rearms it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef p = e.player();
    if (e.hand() == Hand.MAIN_HAND && BONE.equals(p.inventory().mainHand().type())) {
      ENTITY_CLICKS.put(p.uuid(), System.currentTimeMillis());
    }
    if (!raiseStance(p) || e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof MobRef servant)
        || !BONE.equals(p.inventory().mainHand().type()) || !p.uuid().equals(servantOwnersByEntity.get(servant))) {
      return;
    }
    withAdaptedPlayer(p, () -> reroll(p, servant));
  }

  private void reroll(PlayerRef p, MobRef servant) {
    ServantRecord record = records.get(servant.uuid());
    if (record == null) {
      return;
    }
    PlayerProfile profile = getPlayer(p);
    if (getActiveLevel(p) <= 0 || profile == null) {
      return;
    }
    rerolls.put(p.uuid(), System.currentTimeMillis());
    PlayerPreference<ServantRole> slot = TragoulPreferences.slot(record.slot());
    ServantRole chosen = nextRole(preference(p, slot), (ServantRole candidate) -> profile.preferences().set(getId(), slot, candidate));
    if (chosen == null) {
      sfx(p.location(), Sounds.BLOCK_CONDUIT_DEACTIVATE, 0.8F, 1.0F, FxKind.FUNCTIONAL, p);
      return;
    }
    sfx(servant.location(), Sounds.ITEM_ARMOR_EQUIP_CHAIN, 0.8F, 1.0F, FxKind.FUNCTIONAL, p);
    HudStatus.show(p, Text.renderFor(p.uuid(), () -> TextFormat.GRAY + Markup.escape(Text.key("adapt.tragoul.preferences.slot_"
        + (TragoulPreferences.SLOTS.indexOf(slot) + 1)).resolve()) + ": " + TextFormat.WHITE
        + Markup.escape(Text.key("adapt.tragoul.preferences." + chosen.name().toLowerCase(Locale.ROOT)).resolve())));
  }

  /** The first role after {@code current} that {@code choose} accepts, or null when it accepts none. */
  static @Nullable ServantRole nextRole(ServantRole current, Predicate<ServantRole> choose) {
    for (ServantRole candidate = current.next(); candidate != current; candidate = candidate.next()) {
      if (choose.test(candidate)) {
        return candidate;
      }
    }
    return null;
  }

  private void dismissPack(UUID id) {
    threats.remove(id);
    latestTargetRequests.remove(id);
    activeTargetRequests.remove(id);
    servantCurseCooldowns.remove(id);
    rerolls.remove(id);
    CopyOnWriteArrayList<MobRef> list = servants.remove(id);
    showPack(id);
    if (list == null) {
      return;
    }

    for (MobRef servant : list) {
      UUID servantId = servantIdsByEntity.get(servant);
      if (servantId == null) {
        if (!AdaptApi.scheduler().runEntity(servant, () -> removeServantOwned(id, servant, false))) {
          Minions.releaseBurden(id, servant);
        }
        continue;
      }
      servantOwners.remove(servantId);
      servantOwnersByEntity.remove(servant);
      servantIdsByEntity.remove(servant);
      servantThornsCooldowns.remove(servantId);
      pendingLocalRetargets.remove(servantId);
      if (!AdaptApi.scheduler().runEntity(servant, () -> removeServantOwned(id, servant, false))) {
        forgetServant(id, servant, servantId);
      }
    }
  }

  private void handleOwnerDamaged(EntityDamageByEntityEvent e, PlayerRef owner) {
    LivingRef attacker = resolveLivingDamager(e.damager());
    if (attacker == null || attacker.equals(owner) || preference(owner, TragoulPreferences.STANCE) == TragoulPreferences.Stance.PASSIVE) {
      return;
    }

    assignPackTarget(owner, attacker, false);
  }

  private void handleOwnerAttack(EntityDamageByEntityEvent e, LivingRef victim) {
    PlayerRef owner = null;
    if (e.damager() instanceof PlayerRef player) {
      owner = player;
    } else if (e.damager() instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter) {
      owner = shooter;
    }

    if (owner == null || owner.equals(victim) || preference(owner, TragoulPreferences.STANCE) != TragoulPreferences.Stance.ASSIST) {
      return;
    }

    assignPackTarget(owner, victim, false);
  }

  /** Bonecaller: sends the pack after {@code target} unless it is already fighting for its owner. */
  void hunt(PlayerRef owner, LivingRef target) {
    Threat threat = threats.get(owner.uuid());
    if (preference(owner, TragoulPreferences.STANCE) != TragoulPreferences.Stance.PASSIVE
        && (threat == null || System.currentTimeMillis() - threat.stamp() >= getThreatWindowMillis())) {
      assignPackTarget(owner, target, true);
    }
  }

  /** {@code sensed} marks a Bonecaller hunt, which the pack's guards chase past their leash. */
  private void assignPackTarget(PlayerRef owner, LivingRef target, boolean sensed) {
    UUID ownerId = owner.uuid();
    CopyOnWriteArrayList<MobRef> pack = servants.get(ownerId);
    if (pack == null || pack.isEmpty()) {
      return;
    }
    Threat current = threats.get(ownerId);
    TargetRequest queued = latestTargetRequests.get(ownerId);
    long now = System.currentTimeMillis();
    if (queued == null && current != null && current.target().equals(target)) {
      if (sensed) {
        current.markSensed();
      }
      current.refreshStamp(now);
      requestThreatRefresh(current, now);
      return;
    }

    TargetRequest request = new TargetRequest(target, now, sensed);
    latestTargetRequests.put(ownerId, request);
    if (activeTargetRequests.add(ownerId)) {
      scheduleTargetRequest(ownerId, owner);
    }
  }

  private void scheduleTargetRequest(UUID ownerId, PlayerRef owner) {
    if (!AdaptApi.scheduler().runEntity(owner, () -> startTargetRequestOwned(ownerId, owner), TARGET_ASSIGNMENT_DELAY_TICKS)) {
      latestTargetRequests.remove(ownerId);
      activeTargetRequests.remove(ownerId);
    }
  }

  private void startTargetRequestOwned(UUID ownerId, PlayerRef owner) {
    TargetRequest request = latestTargetRequests.get(ownerId);
    if (request == null || !owner.isOnline() || getActiveLevel(owner) <= 0) {
      finishTargetRequestOwned(ownerId, owner, request);
      return;
    }

    LivingRef target = request.target();
    if (!AdaptApi.scheduler().runEntity(target, () -> {
      TargetSnapshot snapshot = captureTargetOwned(owner, target);
      if (!AdaptApi.scheduler().runEntity(owner, () -> completeTargetRequestOwned(ownerId, owner, request, snapshot))) {
        latestTargetRequests.remove(ownerId, request);
        activeTargetRequests.remove(ownerId);
      }
    })) {
      finishTargetRequestOwned(ownerId, owner, request);
      return;
    }
    AdaptApi.scheduler().runEntity(owner, () -> expireTargetRequestOwned(ownerId, owner, request), OWNER_HANDOFF_TIMEOUT_TICKS);
  }

  private void completeTargetRequestOwned(UUID ownerId, PlayerRef owner, TargetRequest request, TargetSnapshot snapshot) {
    if (latestTargetRequests.get(ownerId) != request) {
      if (latestTargetRequests.containsKey(ownerId)) {
        scheduleTargetRequest(ownerId, owner);
      } else {
        activeTargetRequests.remove(ownerId);
      }
      return;
    }

    if (snapshot != null && owner.isOnline() && getActiveLevel(owner) > 0 && canDamageSnapshotOwned(owner, snapshot)) {
      publishThreatOwned(ownerId, owner, snapshot, request.requestedAt(), request.sensed());
    }
    finishTargetRequestOwned(ownerId, owner, request);
  }

  private void expireTargetRequestOwned(UUID ownerId, PlayerRef owner, TargetRequest request) {
    if (latestTargetRequests.get(ownerId) == request) {
      finishTargetRequestOwned(ownerId, owner, request);
    }
  }

  private void finishTargetRequestOwned(UUID ownerId, PlayerRef owner, TargetRequest completed) {
    if (completed != null) {
      latestTargetRequests.remove(ownerId, completed);
    }
    if (latestTargetRequests.containsKey(ownerId)) {
      scheduleTargetRequest(ownerId, owner);
      return;
    }

    activeTargetRequests.remove(ownerId);
    if (latestTargetRequests.containsKey(ownerId) && activeTargetRequests.add(ownerId)) {
      scheduleTargetRequest(ownerId, owner);
    }
  }

  private void publishThreatOwned(UUID ownerId, PlayerRef owner, TargetSnapshot snapshot, long stamp, boolean sensed) {
    Threat previous = threats.get(ownerId);
    boolean newTarget = previous == null || !previous.target().equals(snapshot.entity());
    Threat current;
    if (newTarget) {
      current = new Threat(ownerId, owner, snapshot, stamp, sensed);
      threats.put(ownerId, current);
    } else {
      previous.update(snapshot, stamp);
      if (sensed) {
        previous.markSensed();
      }
      current = previous;
    }

    if (!newTarget) {
      return;
    }

    CopyOnWriteArrayList<MobRef> list = servants.get(ownerId);
    if (list != null) {
      int dispatched = 0;
      for (MobRef servant : list) {
        if (dispatched >= MAX_IMMEDIATE_RETARGETS) {
          break;
        }
        AdaptApi.scheduler().runEntity(servant, () -> assignPriorityTargetOwned(servant, current, true));
        dispatched++;
      }
    }
    fx(owner.location(), FxPriority.COMBAT, FxKind.AESTHETIC, owner).sound(Sounds.ENTITY_SKELETON_AMBIENT, 0.7F, 0.5F);
  }

  private void handleServantHit(EntityDamageByEntityEvent e, MobRef servant, UUID ownerId) {
    LivingRef attacker = resolveLivingDamager(e.damager());
    if (attacker == null || attacker.equals(servant)) {
      return;
    }

    if (isTrackedServant(attacker)) {
      return;
    }

    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    if (owner == null) {
      return;
    }

    long now = System.currentTimeMillis();
    UUID servantId = servant.uuid();
    if (!AdaptApi.scheduler().runEntity(attacker, () -> {
      TargetSnapshot snapshot = captureTargetOwned(owner, attacker);
      if (snapshot != null) {
        AdaptApi.scheduler().runEntity(owner, () -> prepareDefensePerksOwned(owner, servant, servantId, snapshot, now));
      }
    })) {
      servantThornsCooldowns.remove(servantId);
    }
  }

  private void prepareDefensePerksOwned(PlayerRef owner, MobRef servant, UUID servantId, TargetSnapshot attacker, long now) {
    if (!owner.isOnline() || !canDamageSnapshotOwned(owner, attacker)) {
      return;
    }

    Threat threat = threats.get(owner.uuid());
    if (threat != null && threat.target().equals(attacker.entity()) && now - threat.stamp() < getThreatWindowMillis()) {
      threat.update(attacker, now);
    }

    PerkRefs refs = perks();
    boolean thornsApplied = false;
    double reflectedDamage = 0D;
    TragoulThorns thorns = refs.thorns();
    Long thornsUntil = servantThornsCooldowns.get(servantId);
    if (thorns != null && (!(thorns.getConfig().ignorePassiveMobs || thorns.preferenceEnabled(owner, TragoulPreferences.PASSIVE)) || !attacker.passiveOrNeutral())
        && (thornsUntil == null || thornsUntil <= now)) {
      int level = perkLevel(thorns, owner);
      if (level > 0) {
        servantThornsCooldowns.put(servantId, now + 1500L);
        reflectedDamage = thorns.getConfig().damageMultiplierPerLevel * level;
        thornsApplied = reflectedDamage > 0D;
      }
    }

    boolean frailtyApplied = false;
    int frailtyDuration = 0;
    int weaknessAmplifier = 0;
    boolean slowness = false;
    int slownessAmplifier = 0;
    TragoulCurseOfFrailty frailty = refs.frailty();
    Long curseUntil = servantCurseCooldowns.get(attacker.entityId());
    if (frailty != null && (curseUntil == null || curseUntil <= now)) {
      int level = frailty.getActiveLevel(owner);
      if (level > 0) {
        TragoulCurseOfFrailty.Config config = frailty.getConfig();
        servantCurseCooldowns.put(attacker.entityId(), now + config.perAttackerCooldownMillis);
        double levelPercent = frailty.getLevelPercent(level);
        frailtyDuration = Math.max(40, (int) Math.round(config.curseDurationTicksBase + (levelPercent * config.curseDurationTicksFactor)));
        weaknessAmplifier = levelPercent >= 0.8D ? 1 : 0;
        slowness = levelPercent >= config.slownessUnlockPercent;
        slownessAmplifier = config.slownessAmplifier;
        frailtyApplied = true;
      }
    }

    if (!thornsApplied && !frailtyApplied) {
      return;
    }

    DefenseEffect effect = new DefenseEffect(owner, reflectedDamage, thornsApplied, frailtyApplied,
        frailtyDuration, weaknessAmplifier, slowness, slownessAmplifier);
    AdaptApi.scheduler().runEntity(attacker.entity(), () -> applyDefenseEffectOwned(attacker, effect));
    AdaptApi.scheduler().runEntity(servant, () -> playDefenseEffectOwned(servant, servantId, effect));
  }

  private void applyDefenseEffectOwned(TargetSnapshot attacker, DefenseEffect effect) {
    LivingRef target = attacker.entity();
    if (!target.isValid() || target.isDead()) {
      return;
    }

    TragoulThorns thorns = perks().thorns();
    if (effect.thornsApplied() && thorns != null
        && AdaptationDamageTargets.allows(target, thorns.getConfig().ignorePassiveMobs)) {
      TragoulReactiveDamage.apply(() -> AbilityDamage.deal(target, effect.reflectedDamage(), effect.owner()));
    }
    if (effect.frailtyApplied()) {
      target.addEffect(EffectInstance.of(WEAKNESS, effect.frailtyDuration(), effect.weaknessAmplifier()).withAmbient(true));
      if (effect.slowness()) {
        target.addEffect(EffectInstance.of(SLOWNESS, effect.frailtyDuration(), effect.slownessAmplifier()).withAmbient(true));
      }
    }
  }

  private void playDefenseEffectOwned(MobRef servant, UUID servantId, DefenseEffect effect) {
    if (!servant.isValid() || servant.isDead() || !servantOwners.containsKey(servantId)) {
      return;
    }
    Loc location = servant.location().add(0, 1.0D, 0);
    if (effect.thornsApplied()) {
      TragoulCues.play(this, location, TragOulDeclarations.CUE_SERVANT_WARD, FxArgs.EMPTY, FxPriority.TRAIL, effect.owner(),
          (FxEmitter fx) -> fx.particle(Particles.CRIT, 2, 0, 0, 0, 0.15D, 0.02D));
    }
    if (effect.frailtyApplied()) {
      TragoulCues.play(this, location, TragOulDeclarations.CUE_SERVANT_BLIGHT, FxArgs.EMPTY, FxPriority.TRAIL,
          effect.owner(), (FxEmitter fx) -> fx.particle(Particles.WARPED_SPORE, 2, 0, 0, 0, 0.15D, 0.02D));
    }
  }

  private void handleServantDealtDamage(EntityDamageByEntityEvent event, ServantDamager servant, LivingRef victim) {
    ServantFrame.frame().ifPresent(frame -> frame.struck(servant.servant(), victim));
    if (!(event.damager() instanceof ProjectileRef) && !TragoulReactiveDamage.isActive()) {
      scheduleFollowUp(servant.servant(), victim, event.damage());
    }
    PlayerRef owner = AdaptApi.platform().host().player(servant.ownerId());
    if (owner == null) {
      return;
    }

    double finalDamage = event.finalDamage();
    AdaptApi.scheduler().runEntity(victim, () -> {
      TargetSnapshot snapshot = captureTargetOwned(owner, victim);
      if (snapshot != null) {
        AdaptApi.scheduler().runEntity(owner, () -> prepareOffensePerksOwned(owner, servant.servant(), snapshot, finalDamage));
      }
    });
  }

  /**
   * A berserker strikes again half a vanilla swing after a landed hit, for a share of it. Mobs swing on a fixed cadence
   * the platform gives no hook for, so the faster attack rate comes as this second blow. It only lands while the
   * berserker still targets the victim, and passes the same damage rules as any servant hit.
   */
  private void scheduleFollowUp(MobRef servant, LivingRef victim, double landed) {
    ServantRecord record = records.get(servant.uuid());
    if (record == null || !record.has(ServantRole.BERSERKER)) {
      return;
    }
    double amount = landed * ServantRoles.profile(ServantRole.BERSERKER, getConfig()).followUpFraction();
    if (!(amount > 0D)) {
      return;
    }
    AdaptApi.scheduler().runEntity(servant, () -> {
      if (!servant.isValid() || servant.isDead() || !records.containsKey(servant.uuid()) || !victim.equals(servant.target())) {
        return;
      }
      servant.swingHand(Hand.MAIN_HAND);
      AdaptApi.scheduler().runEntity(victim, () -> {
        if (victim.isValid() && !victim.isDead()) {
          TragoulReactiveDamage.apply(() -> victim.damage(amount, servant));
        }
      });
    }, FOLLOW_UP_DELAY_TICKS);
  }

  private void prepareOffensePerksOwned(PlayerRef owner, MobRef servant, TargetSnapshot victim,
                                        double finalDamage) {
    if (!owner.isOnline() || !canDamageSnapshotOwned(owner, victim)) {
      return;
    }

    PerkRefs refs = perks();
    double heal = 0D;
    TragoulSoulSiphon siphon = refs.siphon();
    if (siphon != null) {
      int level = perkLevel(siphon, owner);
      if (level > 0) {
        TragoulSoulSiphon.Config config = siphon.getConfig();
        double levelPercent = siphon.getLevelPercent(level);
        double percent = Math.max(0D, config.healPercentBase + (levelPercent * config.healPercentFactor));
        double cap = Math.max(0.5D, config.healCapPerSecondBase + (levelPercent * config.healCapPerSecondFactor));
        heal = Math.min(cap, finalDamage * percent);
      }
    }

    boolean plague = false;
    TragoulPlagueBearer plagueBearer = refs.plague();
    if (plagueBearer != null && victim.mob() && victim.afflicted()) {
      plague = perkLevel(plagueBearer, owner) > 0;
    }

    if (heal <= 0D && !plague) {
      return;
    }

    OffenseEffect effect = new OffenseEffect(owner.uuid(), heal, plague);
    AdaptApi.scheduler().runEntity(servant, () -> applyOffenseToServantOwned(servant, effect));
    if (plague) {
      AdaptApi.scheduler().runEntity(victim.entity(), () -> applyPlagueOwned(victim, effect.ownerId()));
    }
  }

  private void applyOffenseToServantOwned(MobRef servant, OffenseEffect effect) {
    if (!servantOwnersByEntity.containsKey(servant) || !servant.isValid() || servant.isDead()) {
      return;
    }

    if (effect.heal() > 0D) {
      double attributeMaximum = servant.attributeValue(Attributes.MAX_HEALTH);
      double maxHealth = Double.isNaN(attributeMaximum) ? 20D : attributeMaximum;
      double currentHealth = servant.health();
      double newHealth = Math.min(maxHealth, currentHealth + effect.heal());
      if (newHealth > currentHealth) {
        servant.setHealth(newHealth);
        TragoulCues.play(this, servant.location().add(0, 1.2D, 0), TragOulDeclarations.CUE_SERVANT_MEND, FxArgs.EMPTY,
            FxPriority.TRAIL, AdaptApi.platform().host().player(effect.ownerId()),
            (FxEmitter fx) -> fx.particle(Particles.SOUL, 4, 0, 0, 0, 0.2D, 0.02D));
      }
    }
    if (effect.plague()) {
      TragoulCues.play(this, servant.location().add(0, 1.0D, 0), TragOulDeclarations.CUE_SERVANT_BLIGHT, FxArgs.EMPTY,
          FxPriority.TRAIL, AdaptApi.platform().host().player(effect.ownerId()),
          (FxEmitter fx) -> fx.particle(Particles.SPORE_BLOSSOM_AIR, 2, 0, 0, 0, 0.15D, 0.02D));
    }
  }

  private void applyPlagueOwned(TargetSnapshot victim, UUID ownerId) {
    LivingRef target = victim.entity();
    if (!(target instanceof MobRef mob) || !mob.isValid() || mob.isDead()) {
      return;
    }

    DataHolder pdc = mob.data();
    pdc.set(PLAGUE_OWNER_KEY, ownerId.toString());
    pdc.set(PLAGUE_STAMP_KEY, System.currentTimeMillis());
    if (!pdc.has(PLAGUE_GENERATION_KEY)) {
      pdc.set(PLAGUE_GENERATION_KEY, 0);
    }
  }

  private void scheduleServantPulse(MobRef servant, UUID ownerId) {
    if (!AdaptApi.scheduler().runEntity(servant, () -> {
      UUID servantId = servant.uuid();
      ServantRecord record = records.get(servantId);
      if (!ownerId.equals(servantOwners.get(servantId))) {
        return;
      }

      long now = System.currentTimeMillis();
      if (!servant.isValid() || servant.isDead() || record == null || now >= settledExpiry(servant, record, now)) {
        removeServantOwned(ownerId, servant, true);
        return;
      }

      pulseOwned(servant, servantId, ownerId);
      scheduleServantPulse(servant, ownerId);
    }, getRetargetIntervalTicks())) {
      UUID servantId = servant.uuid();
      forgetServant(ownerId, servant, servantId);
    }
  }

  private void pulseOwned(MobRef servant, UUID servantId, UUID ownerId) {
    ServantRecord record = records.get(servantId);
    ServantOrder order = record == null ? ServantOrder.FREE : record.order();
    if (order.isFree()) {
      if (record == null || !roleStepOwned(servant, record, ownerId)) {
        retargetOwned(servant, servantId, ownerId);
      }
      return;
    }
    LivingRef commanded = order.target();
    boolean holds = order.commandHolds(System.currentTimeMillis(), commanded != null && reachable(servant, commanded));
    if (order.commanded() && !holds) {
      order = record.release(order);
      if (commanded != null && commanded.equals(servant.target())) {
        servant.setTarget(null);
      }
    }
    Loc here = servant.location();
    Loc ownerAt = order.mode() == ServantOrder.Mode.FOLLOW ? sightOwner(record, ownerId) : null;
    Loc anchor = order.anchor();
    LivingRef current = servant.target();
    ServantPulse.Senses senses = new ServantPulse.Senses(holds, distanceSquared(here, ownerAt), distanceSquared(here, anchor),
        current != null && current.isValid() && !current.isDead(), GolemancyRuntime.brainSettings().leashRadius());
    switch (ServantPulse.step(order, senses)) {
      case HUNT -> retargetOwned(servant, servantId, ownerId);
      case ATTACK -> {
        if (!commanded.equals(servant.target())) {
          servant.setTarget(commanded);
        }
      }
      case FOLLOW -> {
        servant.setTarget(null);
        servant.pathTo(ownerAt, ServantPulse.PATH_SPEED);
      }
      case RETURN -> servant.pathTo(anchor, ServantPulse.PATH_SPEED);
      case STAND -> {
      }
    }
  }

  /**
   * What a free servant's role does on its pulse before it looks for a target: a guard that strayed past its leash drops
   * its target and walks back to its owner, and a bowman steps away from a target that closed in. True when the pulse
   * ends there.
   */
  /** Whether {@code servant} is chasing the wounded mob Bonecaller sent the pack after, which no leash cuts short. */
  private boolean chasingSensed(MobRef servant, UUID ownerId) {
    Threat threat = threats.get(ownerId);
    LivingRef target = servant.target();
    return threat != null && threat.sensed() && target != null && target.equals(threat.target());
  }

  private boolean roleStepOwned(MobRef servant, ServantRecord record, UUID ownerId) {
    Loc here = servant.location();
    switch (record.role()) {
      case GUARD -> {
        Loc ownerAt = sightOwner(record, ownerId);
        if (ServantRoles.strayed(distanceSquared(here, ownerAt), getConfig().guardLeashRadius) && !chasingSensed(servant, ownerId)) {
          servant.setTarget(null);
          servant.pathTo(ownerAt, ServantPulse.PATH_SPEED);
          return true;
        }
      }
      case BOWMAN -> {
        LivingRef target = servant.target();
        if (target != null && target.isValid() && AdaptApi.scheduler().owns(target)) {
          Loc threat = target.location();
          if (ServantRoles.crowded(distanceSquared(here, threat), getConfig().bowmanRetreatDistance)) {
            servant.pathTo(ServantRoles.retreatFrom(here, threat), ServantPulse.PATH_SPEED);
          }
        }
      }
      case BERSERKER -> {
      }
    }
    return false;
  }

  private Loc sightOwner(ServantRecord record, UUID ownerId) {
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    if (owner == null) {
      return null;
    }
    if (AdaptApi.scheduler().owns(owner)) {
      return owner.location();
    }
    if (record.lookOut() && !AdaptApi.scheduler().runEntity(owner, () -> record.sighted(owner.location()))) {
      record.lookFailed();
    }
    return record.sighting();
  }

  private static boolean reachable(MobRef servant, LivingRef target) {
    return target.isValid() && !target.isDead() && servant.world().equals(target.world());
  }

  private static double distanceSquared(Loc from, Loc to) {
    if (to == null || !from.world().equals(to.world())) {
      return Double.NaN;
    }
    return from.distanceSquared(to);
  }

  private boolean isCommandedTarget(MobRef servant, LivingRef victim) {
    return ServantPulse.commanded(order(servant), victim, System.currentTimeMillis());
  }

  private static void releaseTarget(MobRef servant, ServantOrder order, long now) {
    if (!ServantPulse.commanded(order, servant.target(), now)) {
      servant.setTarget(null);
    }
  }

  private void retargetOwned(MobRef servant, UUID servantId, UUID ownerId) {
    long now = System.currentTimeMillis();
    Threat threat = threats.get(ownerId);
    if (threat != null && now - threat.stamp() < getThreatWindowMillis()) {
      requestThreatRefresh(threat, now);
      if (assignPriorityTargetOwned(servant, threat, false)) {
        return;
      }
    }

    LivingRef current = servant.target();
    if (current != null && current.has(EntityTrait.MONSTER) && !isTrackedServant(current)) {
      return;
    }
    if (current != null) {
      servant.setTarget(null);
    }

    if (!tryAcquireRetargetSearch()) {
      return;
    }

    ServantRecord record = records.get(servantId);
    double reach = record == null ? 1D : ServantRoles.profile(record.role(), getConfig()).reachMultiplier();
    double range = Math.min(HARD_MAX_TARGET_SEARCH_RADIUS, getTargetSearchRadius() * reach);
    int desiredCandidate = Math.floorMod(servantId.hashCode() + (int) (now / 500L), MAX_LOCAL_TARGET_CANDIDATES);
    LivingRef first = null;
    LivingRef candidate = null;
    int candidateIndex = 0;
    for (EntityRef entity : servant.nearbyEntities(range, range, range)) {
      if (!(entity instanceof LivingRef monster) || !monster.has(EntityTrait.MONSTER) || isTrackedServant(monster)) {
        continue;
      }
      if (first == null) {
        first = monster;
      }
      if (candidateIndex == desiredCandidate) {
        candidate = monster;
        break;
      }
      candidateIndex++;
      if (candidateIndex >= MAX_LOCAL_TARGET_CANDIDATES) {
        break;
      }
    }

    if (candidate == null) {
      candidate = first;
    }
    if (candidate == null) {
      return;
    }

    long token = localRetargetSequence.incrementAndGet();
    if (pendingLocalRetargets.putIfAbsent(servantId, token) != null) {
      return;
    }
    LivingRef selected = candidate;
    if (!AdaptApi.scheduler().runEntity(selected, () -> {
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      TargetSnapshot snapshot = owner == null ? null : captureTargetOwned(owner, selected);
      if (snapshot == null || !AdaptApi.scheduler().runEntity(owner, () -> completeLocalRetargetOwnerOwned(owner, servant, servantId, token, snapshot))) {
        pendingLocalRetargets.remove(servantId, token);
      }
    })) {
      pendingLocalRetargets.remove(servantId, token);
      return;
    }
    AdaptApi.scheduler().runEntity(servant, () -> pendingLocalRetargets.remove(servantId, token), OWNER_HANDOFF_TIMEOUT_TICKS);
  }

  private void completeLocalRetargetOwnerOwned(PlayerRef owner, MobRef servant, UUID servantId, long token, TargetSnapshot target) {
    if (!owner.isOnline() || getActiveLevel(owner) <= 0 || !canDamageSnapshotOwned(owner, target)) {
      pendingLocalRetargets.remove(servantId, token);
      return;
    }

    UUID ownerId = owner.uuid();
    if (!AdaptApi.scheduler().runEntity(servant, () -> completeLocalRetargetServantOwned(servant, servantId, token, ownerId, target))) {
      pendingLocalRetargets.remove(servantId, token);
    }
  }

  private void completeLocalRetargetServantOwned(MobRef servant, UUID servantId, long token,
                                                 UUID ownerId, TargetSnapshot target) {
    try {
      if (!Long.valueOf(token).equals(pendingLocalRetargets.get(servantId))) {
        return;
      }
      if (!ownerId.equals(servantOwners.get(servantId)) || !servant.isValid() || servant.isDead()
          || !ServantPulse.takesPriority(order(servant))) {
        return;
      }

      Threat threat = threats.get(ownerId);
      if (threat != null && System.currentTimeMillis() - threat.stamp() < getThreatWindowMillis()
          && assignPriorityTargetOwned(servant, threat, false)) {
        return;
      }

      LivingRef current = servant.target();
      if (current != null && current.has(EntityTrait.MONSTER) && !isTrackedServant(current)) {
        return;
      }
      if (current != null) {
        servant.setTarget(null);
      }
      if (servant.world().equals(target.world())) {
        servant.setTarget(target.entity());
      }
    } finally {
      pendingLocalRetargets.remove(servantId, token);
    }
  }

  private boolean assignPriorityTargetOwned(MobRef servant, Threat threat, boolean showFx) {
    if (!ServantPulse.takesPriority(order(servant))) {
      return false;
    }
    if (threats.get(threat.ownerId()) != threat || System.currentTimeMillis() - threat.stamp() >= getThreatWindowMillis()) {
      return false;
    }

    TargetSnapshot snapshot = threat.snapshot();
    if (!servant.world().equals(snapshot.world())) {
      return false;
    }

    if (!snapshot.entity().equals(servant.target())) {
      servant.setTarget(snapshot.entity());
    }
    if (showFx) {
      TragoulCues.play(this, servant.location().add(0, 1.0D, 0), TragOulDeclarations.CUE_SERVANT_THREAT, FxArgs.EMPTY,
          FxPriority.COMBAT, threat.owner(), (FxEmitter fx) -> fx.particle(Particles.SCULK_SOUL, 3, 0, 0, 0, 0.2D, 0.02D));
    }
    return true;
  }

  private void requestThreatRefresh(Threat threat, long now) {
    if (!threat.beginRefresh(now)) {
      return;
    }

    LivingRef target = threat.target();
    if (!AdaptApi.scheduler().runEntity(target, () -> {
      PlayerRef owner = threat.owner();
      TargetSnapshot snapshot = captureTargetOwned(owner, target);
      if (!AdaptApi.scheduler().runEntity(owner, () -> completeThreatRefreshOwnerOwned(threat, snapshot))) {
        threat.finishRefresh(System.currentTimeMillis());
        threats.remove(threat.ownerId(), threat);
      }
    })) {
      threat.finishRefresh(now);
      threats.remove(threat.ownerId(), threat);
    }
  }

  private void completeThreatRefreshOwnerOwned(Threat threat, TargetSnapshot snapshot) {
    long now = System.currentTimeMillis();
    try {
      if (threats.get(threat.ownerId()) != threat) {
        return;
      }
      PlayerRef owner = threat.owner();
      if (snapshot == null || !owner.isOnline() || getActiveLevel(owner) <= 0 || !canDamageSnapshotOwned(owner, snapshot)) {
        threats.remove(threat.ownerId(), threat);
        return;
      }
      threat.updateSnapshot(snapshot);
    } finally {
      threat.finishRefresh(now);
    }
  }

  private TargetSnapshot captureTargetOwned(PlayerRef owner, LivingRef target) {
    MinionTargeting.Judged judged = MinionTargeting.captureJudgedOwned(this, owner, target);
    if (judged == null) {
      return null;
    }

    boolean afflicted = target.hasEffect(POISON)
        || target.hasEffect(WITHER);
    return new TargetSnapshot(judged, target instanceof MobRef, afflicted,
        !AdaptationDamageTargets.allows(target, true));
  }

  private boolean canDamageSnapshotOwned(PlayerRef owner, TargetSnapshot target) {
    if (preference(owner, TragoulPreferences.STANCE) == TragoulPreferences.Stance.PASSIVE
        || (preference(owner, TragoulPreferences.STANCE) == TragoulPreferences.Stance.DEFEND && !isDefenseTarget(owner.uuid(), target.entity()))) {
      return false;
    }
    return MinionTargeting.canDamageJudgedOwned(this, owner, target.judged());
  }

  private void removeServantOwned(UUID ownerId, MobRef servant, boolean showFx) {
    UUID servantId = servant.uuid();
    forgetServant(ownerId, servant, servantId);
    if (isServant(servant) && servant.isValid() && !servant.isDead()) {
      AdaptAttributeService.get().clearAllAdapt(servant);
      if (showFx) {
        crumbleFx(servant);
      }
      servant.remove();
    }
  }

  void crumbleFx(MobRef servant) {
    UUID servantOwnerId = getServantOwnerId(servant);
    PlayerRef cause = servantOwnerId == null ? null : AdaptApi.platform().host().player(servantOwnerId);
    TragoulCues.play(this, servant.location().add(0, 1.0D, 0), TragOulDeclarations.CUE_SERVANT_CRUMBLE, FxArgs.EMPTY,
        FxPriority.TRANSITION, cause, (FxEmitter fx) -> fx
            .particle(Particles.SOUL, 4, 0, 0.4D, 0, 0.3D, 0.03D)
            .dustBurst(SERVANT_BONE, 4, 0.3D, 1.0F)
            .chord(Sounds.ENTITY_SKELETON_DEATH, 0.7F, 1.3F, Sounds.BLOCK_BONE_BLOCK_BREAK, 0.4F, 0.9F));
  }

  private static void configureBurden(Config config) {
    Minions.setBurden(config.healthCostEnabled ? config.healthCostPerMinion : 0, config.minimumOwnerMaxHealth);
  }

  private void forgetServant(UUID ownerId, MobRef servant, UUID servantId) {
    servantOwners.remove(servantId, ownerId);
    servantOwnersByEntity.remove(servant, ownerId);
    servantIdsByEntity.remove(servant, servantId);
    servantThornsCooldowns.remove(servantId);
    pendingLocalRetargets.remove(servantId);
    ServantRecord record = records.remove(servantId);
    CopyOnWriteArrayList<MobRef> list = servants.get(ownerId);
    if (list != null) {
      list.remove(servant);
      if (list.isEmpty()) {
        servants.remove(ownerId, list);
      }
    }
    Minions.releaseBurden(ownerId, servant);
    showPack(ownerId);
    if (record != null) {
      for (ServantListener listener : LISTENERS.values()) {
        listener.ended(ownerId, servant);
      }
    }
  }

  /** One lit pip per living servant out of the owner's cap; gone with the last servant. */
  private void showPack(UUID ownerId) {
    if (!HudStatus.capable(ownerId)) {
      return;
    }
    CopyOnWriteArrayList<MobRef> pack = servants.get(ownerId);
    int count = pack == null ? 0 : pack.size();
    if (count == 0) {
      HudStatus.clear(ownerId, this, HudGlyph.CHARGES);
      return;
    }
    HudStatus.charges(ownerId, this, count, Math.max(count, packCaps.getOrDefault(ownerId, count)));
  }

  void playSummonRitual(Loc spawn, PlayerRef cause) {
    timeline(spawn, FxKind.AESTHETIC, cause)
        .duration(12)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(32)
        .frame((fx, tick, progress) -> {
          if (tick == 0) {
            Looks.wave(this, spawn, 1.3D, 0.3D, 6, SERVANT_BONE, FxKind.AESTHETIC, cause);
          }
          if (tick >= 4) {
            double rise = (tick - 4) * 0.15;
            fx.particle(Particles.SOUL, 3, 0, 0.5 + rise, 0, 0.25, 0.03);
            fx.particle(Particles.SCULK_SOUL, 2, 0, 0.5 + rise, 0, 0.2, 0.02);
          }
          if (tick == 0) {
            fx.sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.6F, 0.7F);
          } else if (tick == 11) {
            fx.sound(Sounds.ENTITY_SKELETON_AMBIENT, 0.9F, 0.7F);
          }
        })
        .start();
  }

  private void removeServantRef(UUID ownerId, MobRef servant) {
    forgetServant(ownerId, servant, servant.uuid());
  }

  private LivingRef resolvePriorityTargetOwned(UUID ownerId, PlayerRef owner, long now) {
    Threat threat = threats.get(ownerId);
    if (threat == null || now - threat.stamp() >= getThreatWindowMillis()) {
      return null;
    }

    TargetSnapshot target = threat.snapshot();
    if (!target.world().equals(owner.world()) || !canDamageSnapshotOwned(owner, target)) {
      return null;
    }
    requestThreatRefresh(threat, now);
    return target.entity();
  }

  private boolean isDefenseTarget(UUID ownerId, LivingRef candidate) {
    TargetRequest request = latestTargetRequests.get(ownerId);
    return isPriorityTarget(ownerId, candidate) || (request != null && request.target().equals(candidate));
  }

  private boolean isPriorityTarget(UUID ownerId, LivingRef candidate) {
    Threat threat = threats.get(ownerId);
    return threat != null
        && threat.target().equals(candidate)
        && System.currentTimeMillis() - threat.stamp() < getThreatWindowMillis();
  }

  private void applyServantAttributes(MobRef servant, int level, ServantRole role) {
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.apply(servant, getId().toString(), "health", Attributes.MAX_HEALTH,
        servantAttributeBonus(level, getConfig().healthBonusPerLevel), AttributeOperation.ADD_VALUE);
    attributes.apply(servant, getId().toString(), "attack", Attributes.ATTACK_DAMAGE,
        servantAttributeBonus(level, getConfig().attackBonusPerLevel), AttributeOperation.ADD_VALUE);
    applyRoleAttributes(servant, role);
    double maxHealth = servant.attributeValue(Attributes.MAX_HEALTH);
    if (!Double.isNaN(maxHealth)) {
      servant.setHealth(maxHealth);
    }
  }

  /** Puts the role's shift on top of the plain servant's attributes, replacing a previous role's. */
  void applyRoleAttributes(MobRef servant, ServantRole role) {
    ServantRoles.Profile profile = ServantRoles.profile(role, getConfig());
    AdaptAttributeService attributes = AdaptAttributeService.get();
    String name = getId().toString();
    attributes.apply(servant, name, ROLE_HEALTH, Attributes.MAX_HEALTH, roleShift(profile.healthMultiplier()), AttributeOperation.ADD_MULTIPLIED_TOTAL);
    attributes.apply(servant, name, ROLE_ATTACK, Attributes.ATTACK_DAMAGE, roleShift(profile.meleeMultiplier()), AttributeOperation.ADD_MULTIPLIED_TOTAL);
    attributes.apply(servant, name, ROLE_SPEED, Attributes.MOVEMENT_SPEED, roleShift(profile.speedMultiplier()), AttributeOperation.ADD_MULTIPLIED_TOTAL);
    attributes.apply(servant, name, ROLE_REACH, Attributes.FOLLOW_RANGE, roleShift(profile.reachMultiplier()), AttributeOperation.ADD_MULTIPLIED_TOTAL);
  }

  /** The multiply-total modifier that turns an attribute into {@code multiplier} times itself. */
  static double roleShift(double multiplier) {
    return Double.isFinite(multiplier) ? Math.max(0D, multiplier) - 1D : 0D;
  }

  /**
   * Gives a living servant a new role: its hands and role shift change, its armor stays, and it keeps the same share of
   * its health. Call on the servant's thread.
   */
  void rearm(MobRef servant, ServantRecord record, ServantRole role, int level) {
    double before = servant.attributeValue(Attributes.MAX_HEALTH);
    double share = Double.isNaN(before) || before <= 0D ? 1D : Math.min(1D, servant.health() / before);
    record.role(role);
    armHands(servant, Math.max(1, level), role, ThreadLocalRandom.current());
    applyRoleAttributes(servant, role);
    UUID ownerId = servantOwnersByEntity.get(servant);
    if (ownerId != null && ServantRise.mark(servant, ownerId, role.ordinal())) {
      TragoulCues.play(this, servant, TragOulDeclarations.CUE_ROLE_SWITCH,
          FxArgs.builder().integer("role", role.ordinal()).build(), FxPriority.COMBAT, null, (FxEmitter ignored) -> {
          });
    }
    double after = servant.attributeValue(Attributes.MAX_HEALTH);
    if (!Double.isNaN(after) && after > 0D) {
      servant.setHealth(Math.max(0.5D, after * share));
    }
  }

  static double servantAttributeBonus(int level, double bonusPerLevel) {
    return level * bonusPerLevel;
  }

  private void equipServant(MobRef servant, int level, ServantRole role, ThreadLocalRandom random) {
    int tier = getGearTier(level);
    double pieceChance = ServantRoles.profile(role, getConfig()).armorChance();
    double enchantChance = enchantChance(level, tier);
    if (random.nextDouble() < pieceChance) {
      servant.setEquipment(EquipmentSlot.HEAD, rollPiece(random, HELMETS[tier], enchantChance, PROTECTION));
    }
    if (random.nextDouble() < pieceChance) {
      servant.setEquipment(EquipmentSlot.CHEST, rollPiece(random, CHESTPLATES[tier], enchantChance, PROTECTION));
    }
    if (random.nextDouble() < pieceChance) {
      servant.setEquipment(EquipmentSlot.LEGS, rollPiece(random, LEGGINGS[tier], enchantChance, PROTECTION));
    }
    if (random.nextDouble() < pieceChance) {
      servant.setEquipment(EquipmentSlot.FEET, rollPiece(random, BOOTS[tier], enchantChance, PROTECTION));
    }

    armHands(servant, level, role, random);

    servant.setEquipmentDropChance(EquipmentSlot.HEAD, 0f);
    servant.setEquipmentDropChance(EquipmentSlot.CHEST, 0f);
    servant.setEquipmentDropChance(EquipmentSlot.LEGS, 0f);
    servant.setEquipmentDropChance(EquipmentSlot.FEET, 0f);
    servant.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0f);
    servant.setEquipmentDropChance(EquipmentSlot.OFF_HAND, 0f);
  }

  /** A sword and shield for a guard, a bow for a bowman, an axe for a berserker; a skeleton picks its attack from them. */
  private void armHands(MobRef servant, int level, ServantRole role, ThreadLocalRandom random) {
    int tier = getGearTier(level);
    double enchantChance = enchantChance(level, tier);
    switch (role) {
      case GUARD -> {
        servant.setEquipment(EquipmentSlot.MAIN_HAND, rollPiece(random, SWORDS[tier], enchantChance, SHARPNESS));
        servant.setEquipment(EquipmentSlot.OFF_HAND, rollPiece(random, SHIELD_POOL, 0D, SHARPNESS));
      }
      case BOWMAN -> {
        servant.setEquipment(EquipmentSlot.MAIN_HAND, rollPiece(random, BOW_POOL, enchantChance, POWER));
        servant.setEquipment(EquipmentSlot.OFF_HAND, null);
      }
      case BERSERKER -> {
        servant.setEquipment(EquipmentSlot.MAIN_HAND, rollPiece(random, AXES[tier], enchantChance, SHARPNESS));
        servant.setEquipment(EquipmentSlot.OFF_HAND, null);
      }
    }
  }

  private double enchantChance(int level, int tier) {
    return tier == 0 ? 0 : Math.max(0, getConfig().enchantChanceBase + (getLevelPercent(level) * getConfig().enchantChanceFactor));
  }

  private ItemRef rollPiece(ThreadLocalRandom random, Id[] pool, double enchantChance, Id enchantment) {
    Id material = pool[random.nextInt(pool.length)];
    ItemRef item = AdaptApi.platform().host().items().create(material);
    if (enchantChance > 0 && random.nextDouble() < enchantChance) {
      item.setEnchantment(enchantment, 1 + random.nextInt(2));
    }
    return item;
  }

  private static ItemRef bone(int amount) {
    return AdaptApi.platform().host().items().create(BONE, amount);
  }

  private static MobRef asServant(EntityRef entity) {
    return entity instanceof MobRef mob && isServant(mob) ? mob : null;
  }

  private int getGearTier(int level) {
    return switch (Math.min(Math.max(level, 1), 5)) {
      case 1, 2 -> 0;
      case 3, 4 -> 1;
      default -> 2;
    };
  }

  private PerkRefs perks() {
    PerkRefs local = perkRefs;
    if (local != null) {
      return local;
    }

    if (getSkill() == null) {
      return new PerkRefs(null, null, null, null, null, null);
    }

    TragoulThorns thornsRef = null;
    TragoulSoulSiphon siphonRef = null;
    TragoulCurseOfFrailty frailtyRef = null;
    TragoulCorpseExplosion novaRef = null;
    TragoulPlagueBearer plagueRef = null;
    PlagueNova plagueNovaRef = null;
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof TragoulThorns found) {
        thornsRef = found;
      } else if (adaptation instanceof TragoulSoulSiphon found) {
        siphonRef = found;
      } else if (adaptation instanceof TragoulCurseOfFrailty found) {
        frailtyRef = found;
      } else if (adaptation instanceof TragoulCorpseExplosion found) {
        novaRef = found;
      } else if (adaptation instanceof TragoulPlagueBearer found) {
        plagueRef = found;
      }
    }

    for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
      if (upgrade instanceof PlagueNova found) {
        plagueNovaRef = found;
      }
    }

    local = new PerkRefs(thornsRef, siphonRef, frailtyRef, novaRef, plagueRef, plagueNovaRef);
    perkRefs = local;
    return local;
  }

  /** The perk's own level, or the level the upgrade that replaced it lends, so servants keep it after an upgrade. */
  private static int perkLevel(Adaptation<?> perk, PlayerRef owner) {
    return Mutations.level(perk, (Adaptation<?> held) -> held.getActiveLevel(owner));
  }

  private static LivingRef resolveLivingDamager(EntityRef damager) {
    if (damager instanceof LivingRef living) {
      return living;
    }

    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      return shooter;
    }

    return null;
  }

  /**
   * Whether {@code damager}, or the shooter behind it, is a minion of {@code victim}: a servant, decoy, golem or any
   * registered minion never hurts the player who owns it.
   */
  static boolean hitsOwnOwner(@Nullable EntityRef damager, PlayerRef victim) {
    EntityRef source = damager;
    if (source instanceof ProjectileRef projectile && projectile.shooter() != null) {
      source = projectile.shooter();
    }
    if (source == null || source.uuid().equals(victim.uuid())) {
      return false;
    }
    return Minions.ownerOf(source).map(victim.uuid()::equals).orElse(false);
  }

  private ServantDamager resolveServantDamager(EntityRef damager) {
    EntityRef source = damager;
    if (source instanceof ProjectileRef projectile && projectile.shooter() != null) {
      source = projectile.shooter();
    }

    MobRef skeleton = asServant(source);
    if (skeleton != null) {
      UUID ownerId = servantOwnersByEntity.get(skeleton);
      if (ownerId != null) {
        return new ServantDamager(skeleton, ownerId);
      }
    }

    return null;
  }

  private UUID resolveServantOwnerOwned(MobRef servant) {
    UUID ownerId = servantOwnersByEntity.get(servant);
    if (ownerId != null) {
      return ownerId;
    }

    ownerId = getServantOwnerId(servant);
    if (ownerId == null) {
      return null;
    }
    UUID servantId = servant.uuid();
    servantOwners.put(servantId, ownerId);
    servantOwnersByEntity.put(servant, ownerId);
    servantIdsByEntity.put(servant, servantId);
    return ownerId;
  }

  private boolean isTrackedServant(LivingRef entity) {
    MobRef skeleton = asServant(entity);
    return skeleton != null && servantOwnersByEntity.containsKey(skeleton);
  }

  private boolean tryAcquireRetargetSearch() {
    long epoch = System.currentTimeMillis() / 50L;
    while (true) {
      long state = retargetBudgetState.get();
      long stateEpoch = state >>> 16;
      long count = state & RETARGET_BUDGET_COUNT_MASK;
      long next;
      if (stateEpoch != epoch) {
        next = (epoch << 16) | 1L;
      } else {
        if (count >= MAX_RETARGET_SEARCHES_PER_TICK) {
          return false;
        }
        next = state + 1L;
      }
      if (retargetBudgetState.compareAndSet(state, next)) {
        return true;
      }
    }
  }

  private int getServantCap(int level) {
    int configured = Math.max(1, (int) Math.round(level * getConfig().servantCapPerLevel));
    return Math.min(HARD_MAX_SERVANTS_PER_OWNER, configured);
  }

  private int getServantCap(int level, int golemancyLevel) {
    Config config = getConfig();
    return servantCap(getServantCap(level), golemancyCapBonus(golemancyLevel, config.golemancyCapBonusEveryLevels, config.golemancyCapBonusMax));
  }

  private int getDurationTicks(int level, int golemancyLevel) {
    Config config = getConfig();
    return (int) Math.round(getDurationTicks(level)
        * golemancyDurationMultiplier(golemancyLevel, config.golemancyDurationBonusPerLevel, config.golemancyDurationBonusMax));
  }

  private int golemancyLevel(PlayerRef player) {
    PlayerProfile adaptPlayer = getPlayer(player);
    Id golemancy = Id.parseAdapt(GOLEMANCY_SKILL);
    SkillProgress line = adaptPlayer == null ? null : adaptPlayer.skill(golemancy);
    if (line == null) {
      return 0;
    }
    return golemancyLevel(AdaptApi.content().skill(golemancy).orElse(null), line);
  }

  private int getBoneCost(int level) {
    return Math.max(1, (int) Math.round(getConfig().boneCostBase - (getLevelPercent(level) * getConfig().boneCostReduction)));
  }

  /** The lifetime a summon at {@code level} grants for {@code grantedTicks}: capped, traded for damage, or permanent. */
  ServantLifetime lifetime(int level, int grantedTicks) {
    Config config = getConfig();
    boolean permanent = config.permanentAtLevel > 0 && level >= config.permanentAtLevel;
    return ServantLifetime.of(grantedTicks, permanent, config.lifetimeCeilingTicks, config.damageBonusPerExtraTenSeconds);
  }

  int getDurationTicks(int level) {
    return Math.max(100, (int) Math.round(getConfig().durationTicksBase + (getLevelPercent(level) * getConfig().durationTicksFactor)));
  }

  private long getCooldownMillis(int level) {
    return Math.max(1000L, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }

  private int getRetargetIntervalTicks() {
    return Math.max(MIN_RETARGET_INTERVAL_TICKS, getConfig().retargetIntervalTicks);
  }

  private double getTargetSearchRadius() {
    return Math.min(HARD_MAX_TARGET_SEARCH_RADIUS, Math.max(1D, getConfig().targetSearchRadius));
  }

  private long getThreatWindowMillis() {
    return Math.max(0L, getConfig().playerThreatWindowMillis);
  }

  @Override
  protected void onConfigReload(Config previousConfig, Config newConfig) {
    super.onConfigReload(previousConfig, newConfig);
    configureBurden(newConfig);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    servantCurseCooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
    servantThornsCooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
    rerolls.entrySet().removeIf(entry -> now - entry.getValue() >= REROLL_GESTURE_MILLIS);
    long window = getThreatWindowMillis();
    threats.entrySet().removeIf(entry -> now - entry.getValue().stamp() > window);
  }

  private static final class Threat {
    private final UUID ownerId;
    private final PlayerRef owner;
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private volatile TargetSnapshot snapshot;
    private volatile long stamp;
    private volatile long nextRefreshAt;
    private volatile boolean sensed;

    private Threat(UUID ownerId, PlayerRef owner, TargetSnapshot snapshot, long stamp, boolean sensed) {
      this.sensed = sensed;
      this.ownerId = ownerId;
      this.owner = owner;
      this.snapshot = snapshot;
      this.stamp = stamp;
      this.nextRefreshAt = stamp + THREAT_REFRESH_MILLIS;
    }

    private UUID ownerId() {
      return ownerId;
    }

    private boolean sensed() {
      return sensed;
    }

    private void markSensed() {
      sensed = true;
    }

    private PlayerRef owner() {
      return owner;
    }

    private LivingRef target() {
      return snapshot.entity();
    }

    private TargetSnapshot snapshot() {
      return snapshot;
    }

    private long stamp() {
      return stamp;
    }

    private void refreshStamp(long refreshedAt) {
      stamp = refreshedAt;
    }

    private void update(TargetSnapshot refreshed, long refreshedAt) {
      snapshot = refreshed;
      stamp = refreshedAt;
    }

    private void updateSnapshot(TargetSnapshot refreshed) {
      snapshot = refreshed;
    }

    private boolean beginRefresh(long now) {
      return now >= nextRefreshAt && refreshPending.compareAndSet(false, true);
    }

    private void finishRefresh(long now) {
      nextRefreshAt = now + THREAT_REFRESH_MILLIS;
      refreshPending.set(false);
    }
  }

  private record TargetRequest(LivingRef target, long requestedAt, boolean sensed) {
  }

  private record TargetSnapshot(MinionTargeting.Judged judged, boolean mob, boolean afflicted,
                                boolean passiveOrNeutral) {
    private LivingRef entity() {
      return judged.candidate().entity();
    }

    private UUID entityId() {
      return judged.candidate().entityId();
    }

    private WorldRef world() {
      return judged.candidate().location().world();
    }
  }

  private record ServantDamager(MobRef servant, UUID ownerId) {
  }

  private record DefenseEffect(PlayerRef owner, double reflectedDamage, boolean thornsApplied,
                               boolean frailtyApplied, int frailtyDuration, int weaknessAmplifier,
                               boolean slowness, int slownessAmplifier) {
  }

  private record OffenseEffect(UUID ownerId, double heal, boolean plague) {
  }

  private record PerkRefs(TragoulThorns thorns, TragoulSoulSiphon siphon,
                          TragoulCurseOfFrailty frailty,
                          TragoulCorpseExplosion nova,
                          TragoulPlagueBearer plague,
                          PlagueNova plagueNova) {
  }

  static final class ServantRecord {
    private volatile long expiresAt;
    private final int slot;
    private final double damageBonus;
    private final Set<ServantRole> extraRoles = ConcurrentHashMap.newKeySet();
    private volatile int slots = 1;
    private volatile double buffBonus;
    private volatile boolean buffFireImmune;
    private volatile long buffUntil;
    private final AtomicReference<ServantOrder> order = new AtomicReference<>(ServantOrder.FREE);
    private final AtomicBoolean lookPending = new AtomicBoolean();
    private volatile ServantRole role;
    private volatile Loc sighting;

    private ServantRecord(long expiresAt, int slot, ServantRole role, double damageBonus) {
      this.expiresAt = expiresAt;
      this.slot = slot;
      this.role = role;
      this.damageBonus = damageBonus;
    }

    private long expiresAt() {
      return expiresAt;
    }

    private void expiresAt(long next) {
      expiresAt = next;
    }

    private int slots() {
      return slots;
    }

    private void slots(int next) {
      slots = next;
    }

    /** True when the servant fights as {@code role} or was given its tricks. */
    boolean has(ServantRole role) {
      return this.role == role || extraRoles.contains(role);
    }

    private void addRole(ServantRole role) {
      extraRoles.add(role);
    }

    private void buff(double bonus, boolean fireImmune, long until) {
      buffBonus = bonus;
      buffFireImmune = fireImmune;
      buffUntil = until;
    }

    private double buffBonus(long now) {
      return now < buffUntil ? buffBonus : 0D;
    }

    private boolean fireImmune(long now) {
      return buffFireImmune && now < buffUntil;
    }

    /** The loadout slot, counted from 0, whose role this servant takes. */
    int slot() {
      return slot;
    }

    ServantRole role() {
      return role;
    }

    private void role(ServantRole next) {
      role = next;
    }

    private double damageBonus() {
      return damageBonus;
    }

    private ServantOrder order() {
      return order.get();
    }

    private void order(ServantOrder next) {
      order.set(next);
    }

    private ServantOrder release(ServantOrder expected) {
      ServantOrder released = expected.released();
      return order.compareAndSet(expected, released) ? released : order.get();
    }

    private boolean lookOut() {
      return lookPending.compareAndSet(false, true);
    }

    private void lookFailed() {
      lookPending.set(false);
    }

    private void sighted(Loc at) {
      sighting = at;
      lookPending.set(false);
    }

    private Loc sighting() {
      return sighting;
    }
  }

  private static final class ServantMinionKind implements MinionKind {
    @Override
    public boolean matches(EntityRef entity) {
      return isServant(entity);
    }

    @Override
    public UUID ownerOf(EntityRef entity) {
      return getServantOwnerId(entity);
    }
  }

  @ConfigDescription("Sneak right-click with bones to raise a pack of skeletal servants, each a guard, bowman or berserker by your loadout, that gear up with your level, inherit your Tragoul perks, and hunt whatever you strike or whoever strikes you.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Bones consumed per summon before level scaling.", impact = "Higher values make summoning more expensive at low levels.")
    double boneCostBase = 8;
    @ConfigDoc(value = "Bone cost reduction granted at max level.", impact = "Higher values make summoning cheaper as the player levels.")
    double boneCostReduction = 5;
    @ConfigDoc(value = "Servant lifetime in ticks before level scaling.", impact = "Higher values keep each servant alive longer.")
    double durationTicksBase = 0;
    @ConfigDoc(value = "Additional servant lifetime ticks granted at max level.", impact = "Higher values increase the level-scaled lifetime growth.")
    double durationTicksFactor = 4000;
    @ConfigDoc(value = "Longest a servant lasts in ticks; 2400 is 2 minutes. Lifetime granted past this is not added as time but becomes extra servant damage.", impact = "Higher values let timed servants last longer before extra lifetime turns into damage.")
    int lifetimeCeilingTicks = 2400;
    @ConfigDoc(value = "Adaptation level from which summoned servants never expire; 0 keeps every servant timed.", impact = "Lower values make servants permanent sooner.")
    int permanentAtLevel = 3;
    @ConfigDoc(value = "Extra servant damage per 10 seconds of lifetime granted past the ceiling, as a fraction. 0.015 is 1.5% more damage per 10 seconds.", impact = "Higher values make levels and Golemancy lifetime past the ceiling hit harder.")
    double damageBonusPerExtraTenSeconds = 0.015;
    @ConfigDoc(value = "Summon cooldown in milliseconds before level scaling.", impact = "Higher values slow how often a servant can be summoned.")
    double cooldownMillisBase = 10000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds granted at max level.", impact = "Higher values let high levels summon more often.")
    double cooldownMillisFactor = 9000;
    @ConfigDoc(value = "Living servants allowed per adaptation level, with a hard runtime ceiling of 16 per owner.", impact = "Higher values let one necromancer field a larger pack up to the server-safety ceiling.")
    double servantCapPerLevel = 1.0;
    @ConfigDoc(value = "Replaces the oldest living servant when summoning at the cap.", impact = "False quietly refuses the summon instead of recycling the oldest servant.")
    boolean replaceOldestAtCap = true;
    @ConfigDoc(value = "Window in milliseconds during which the entity the owner last hit or was hit by stays the pack's priority target.", impact = "Higher values keep servants hunting the marked target for longer after the last combat event.")
    long playerThreatWindowMillis = 5000;
    @ConfigDoc(value = "Base chance for an equipped piece to receive an enchantment at mid gear tiers.", impact = "Higher values enchant servant gear more often before level scaling.")
    double enchantChanceBase = 0.0;
    @ConfigDoc(value = "Additional enchant chance granted at max level.", impact = "Higher values make high-level servants spawn with enchanted gear more often.")
    double enchantChanceFactor = 0.45;
    @ConfigDoc(value = "Guard max health as a multiple of a plain servant's.", impact = "Higher values make sword-and-shield guards harder to kill.")
    double guardHealthMultiplier = 1.2;
    @ConfigDoc(value = "Guard melee damage as a multiple of a plain servant's.", impact = "Higher values make guards hit harder.")
    double guardDamageMultiplier = 0.75;
    @ConfigDoc(value = "Chance for each armor slot of a new guard to hold a piece, 0-1.", impact = "Higher values armor guards more heavily.")
    double guardArmorChance = 0.8;
    @ConfigDoc(value = "Share of a hit from within 60 degrees of where a guard faces that its shield stops, 0-1.", impact = "Higher values make guards shrug off attacks they face.")
    double guardFrontBlockFraction = 0.4;
    @ConfigDoc(value = "Blocks a guard may stray from its owner before it drops its target and walks back; 0 lets guards roam.", impact = "Lower values keep guards closer to their owner.")
    double guardLeashRadius = 8;
    @ConfigDoc(value = "Bowman max health as a multiple of a plain servant's.", impact = "Higher values make bowmen harder to kill.")
    double bowmanHealthMultiplier = 0.75;
    @ConfigDoc(value = "Bowman arrow damage as a multiple of a plain servant archer's.", impact = "Higher values make bowmen shoot harder.")
    double bowmanArrowDamageMultiplier = 1.25;
    @ConfigDoc(value = "Chance for each armor slot of a new bowman to hold a piece, 0-1.", impact = "Higher values armor bowmen more heavily.")
    double bowmanArmorChance = 0.35;
    @ConfigDoc(value = "Blocks inside which a bowman steps back from its target; 0 lets bowmen stand their ground.", impact = "Higher values make bowmen keep more distance.")
    double bowmanRetreatDistance = 5;
    @ConfigDoc(value = "Berserker max health as a multiple of a plain servant's.", impact = "Higher values make berserkers harder to kill.")
    double berserkerHealthMultiplier = 0.8;
    @ConfigDoc(value = "Berserker melee damage as a multiple of a plain servant's, on top of the axe's own higher damage.", impact = "Higher values make berserkers hit harder.")
    double berserkerDamageMultiplier = 1.0;
    @ConfigDoc(value = "Chance for each armor slot of a new berserker to hold a piece, 0-1.", impact = "Higher values armor berserkers more heavily.")
    double berserkerArmorChance = 0.3;
    @ConfigDoc(value = "Berserker movement speed as a multiple of a plain skeleton's.", impact = "Higher values let berserkers close in faster.")
    double berserkerSpeedMultiplier = 1.15;
    @ConfigDoc(value = "Berserker target search radius and follow range as a multiple of a plain servant's, still capped at 24 blocks of search.", impact = "Higher values let berserkers chase targets further.")
    double berserkerChaseMultiplier = 1.5;
    @ConfigDoc(value = "Share of a landed berserker hit struck again half a swing later, 0-1; 0 turns the second blow off.", impact = "Higher values raise berserker damage per second.")
    double berserkerFollowUpFraction = 0.35;
    @ConfigDoc(value = "Bonus max health granted to servants per adaptation level.", impact = "Higher values make servants tankier as the owner levels.")
    double healthBonusPerLevel = 3.0;
    @ConfigDoc(value = "Bonus attack damage granted to servants per adaptation level.", impact = "Higher values make servants hit harder as the owner levels.")
    double attackBonusPerLevel = 1.0;
    @ConfigDoc(value = "Ticks between servant retarget pulses, clamped to at least 10 ticks.", impact = "Lower values retarget faster but cannot exceed the server-safety cadence.")
    int retargetIntervalTicks = 20;
    @ConfigDoc(value = "Radius the servant scans for hostile mobs to attack, capped at 24 blocks.", impact = "Higher values let the servant acquire targets further away up to the bounded search radius.")
    double targetSearchRadius = 12;
    @ConfigDoc(value = "XP granted per servant summon into a free pack slot; a summon that replaces the oldest servant pays none.", impact = "Higher values accelerate skill progression from this adaptation.")
    double xpPerSummon = 30;
    @ConfigDoc(value = "Enables the owner max health upkeep while servants are alive.", impact = "False lets the necromancer field servants with no health cost.")
    boolean healthCostEnabled = true;
    @ConfigDoc(value = "Max health removed from the owner per living servant.", impact = "Higher values make maintaining a large pack of servants more punishing.")
    double healthCostPerMinion = 2.0;
    @ConfigDoc(value = "Lowest max health the servant upkeep can reduce the owner to.", impact = "Higher values guarantee the owner keeps more health while servants are active.")
    double minimumOwnerMaxHealth = 4.0;
    @ConfigDoc(value = "Golemancy skill levels needed for each extra living servant on top of the level cap.", impact = "Lower values give Golemancers extra servants sooner; 0 turns the bonus off.")
    int golemancyCapBonusEveryLevels = 20;
    @ConfigDoc(value = "Most extra living servants that Golemancy skill levels can add, still within the hard ceiling of 16 per owner.", impact = "Higher values let high-level Golemancers field larger packs.")
    int golemancyCapBonusMax = 2;
    @ConfigDoc(value = "Fraction added to servant lifetime per Golemancy skill level. 0.01 is 1% longer per level.", impact = "Higher values keep a Golemancer's servants alive longer.")
    double golemancyDurationBonusPerLevel = 0.01;
    @ConfigDoc(value = "Most extra servant lifetime that Golemancy skill levels can add, as a fraction. 0.5 is 50% longer.", impact = "Higher values raise the lifetime ceiling for high-level Golemancers.")
    double golemancyDurationBonusMax = 0.5;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
