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

package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemFit;
import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMend;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRepairXp;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemSnapshot;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.golemancy.CopperCare;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;


public class GolemMending extends SimpleAdaptation<GolemMending.Config> {

  private static final int PATCH_TICKS = 100;
  public static final Id ID = Id.adapt("golem/mending");
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final long SWEEP_INTERVAL_MILLIS = 5_000L;
  private static final long REPAIR_WINDOW_MILLIS = 1_000L;
  private static final long MILLIS_PER_SECOND = 1_000L;
  private static final int TICKS_PER_SECOND = 20;
  private static final int FIRST_ARMOR_SLOT = 36;
  private static final int LAST_ARMOR_SLOT = 39;
  private static final double MAX_FIELD_REPAIR_RADIUS = 64D;

  private static final CopyOnWriteArrayList<BiFunction<GolemHandle, Loc, Loc>> CORE_DROPS = new CopyOnWriteArrayList<>();

  private volatile GolemMend.Mender mender;
  private final Map<UUID, PendingRepair> repairs = new ConcurrentHashMap<>();
  private final Map<UUID, Long> fieldRepairReady = new ConcurrentHashMap<>();

  public GolemMending() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.golemancy.mending");
    setIcon(Id.minecraft("glistering_melon_slice"));
    setInterval(SWEEP_INTERVAL_MILLIS);
  }

  @Override
  public void unregister() {
    GolemMend.Mender registered = mender;
    mender = null;
    if (registered != null) {
      GolemMend.unregister(registered);
    }
    repairs.clear();
    fieldRepairReady.clear();
    super.unregister();
  }

  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, Format.pc(MendingRules.healBonus(config.healBonusByLevel, level), 0), 1);
    unlockLore(v, Text.key("adapt.golemancy.mending.lore2"));
    boolean ownerRegen = GolemancyRules.unlocked(level, config.ownerRegenLevel);
    boolean homeRegen = GolemancyRules.unlocked(level, config.homeRegenLevel);
    if (ownerRegen) {
      statLore(v, config.ownerRegenAmount, 3);
    }
    if (homeRegen) {
      statLore(v, config.homeRegenAmount, 4);
    }
    if (ownerRegen || homeRegen) {
      statLore(v, TextFormat.YELLOW, "* ", config.regenIntervalSeconds, 5);
    }
    if (GolemancyRules.unlocked(level, config.shatterLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.mending.lore6"));
    }
    if (GolemancyRules.unlocked(level, config.rebornLevel)) {
      statLore(v, config.rebornResistanceSeconds, 7);
      unlockLore(v, Text.key("adapt.golemancy.mending.lore8"));
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !repairs.isEmpty() || !fieldRepairReady.isEmpty();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    repairs.values().removeIf(repair -> now >= repair.until());
    fieldRepairReady.values().removeIf(ready -> now >= ready);
  }



  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    Hand hand = e.hand();
    if (!(e.clicked() instanceof LivingRef target) || !AdaptApi.scheduler().owns(target) || GolemancyRuntime.excluded(target)) {
      return;
    }
    ItemRef held = player.inventory().hand(hand);
    if (held.isEmpty()) {
      return;
    }
    if (hand == Hand.MAIN_HAND && player.isSneaking() && target instanceof MobRef golem && rebuilds(golem, held)) {
      e.setCancelled(true);
      rebuild(player, golem, held);
      return;
    }
    if (GolemItems.isGolemItem(held)) {
      return;
    }
    MendingRules.Remedy.of(held.type())
        .filter(remedy -> mendable(player, target, remedy))
        .ifPresent(remedy -> mend(e, player, target, remedy));
  }

  private boolean rebuilds(MobRef golem, ItemRef held) {
    return rebuildable(golem) && GolemItems.kindOf(held).filter(kind -> kind == GolemItemKind.SHATTERED_CORE).isPresent();
  }

  /** A summoned golem never takes vanilla iron repair. */
  @Handle(priority = EventPriority.LOW)
  public void onSummonedRepair(PlayerInteractEntityEvent e) {
    if (e.clicked() instanceof MobRef golem && IRON_GOLEM.equals(golem.type()) && IRON_INGOT.equals(SkillGolemancy.heldType(e.player(), e.hand()))
        && GolemancyRuntime.handle(golem).map(GolemHandle::summoned).orElse(Boolean.FALSE)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onIngotRepair(PlayerInteractEntityEvent e) {
    if (!(e.clicked() instanceof MobRef golem) || !IRON_GOLEM.equals(golem.type()) || !IRON_INGOT.equals(SkillGolemancy.heldType(e.player(), e.hand()))) {
      return;
    }
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isEmpty() || bound.get().summoned()) {
      return;
    }
    double bonus = MendingRules.ingotBonus(getConfig().healBonusByLevel, ownerEffectLevel(bound.get().owner()));
    if (bonus <= 0D) {
      return;
    }
    UUID golemId = golem.uuid();
    PendingRepair repair = new PendingRepair(bonus, System.currentTimeMillis() + REPAIR_WINDOW_MILLIS);
    repairs.put(golemId, repair);
    if (!AdaptApi.scheduler().runEntity(golem, () -> repairs.remove(golemId, repair), 1)) {
      repairs.remove(golemId, repair);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    if (e.reason() != EntityRegainHealthEvent.Reason.CUSTOM || repairs.isEmpty()) {
      return;
    }
    PendingRepair repair = repairs.remove(e.entity().uuid());
    if (repair != null && System.currentTimeMillis() < repair.until()) {
      e.setAmount(e.amount() + repair.bonus());
    }
  }

  /** Field Repair: with the Command group, a badly hurt golem near you is repaired at once from the repair items you carry. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef golem)) {
      return;
    }
    GolemHandle handle = GolemancyRuntime.handle(golem).orElse(null);
    if (handle == null || !fieldRepair(handle.owner())) {
      return;
    }
    PlayerProfile owner = AdaptApi.players().find(handle.owner()).orElse(null);
    if (owner != null) {
      AdaptApi.scheduler().runEntity(golem, () -> fieldRepair(owner.player(), golem, handle), 1);
    }
  }

  boolean fieldRepair(UUID owner) {
    return GolemGroupPerks.active(owner, GolemGroupPerks.COMMAND);
  }

  /** Heals {@code golem} by the Field Repair fraction of its health, paid with the owner's repair items at the usual rate. */
  void fieldRepair(PlayerRef player, MobRef golem, GolemHandle handle) {
    Config config = getConfig();
    if (!golem.isValid() || golem.isDead() || !player.isOnline() || !AdaptApi.scheduler().owns(player)) {
      return;
    }
    Loc at = golem.location();
    Loc from = player.location();
    double radius = config.masterworkFieldRepairRadius;
    if (!at.sameWorld(from) || at.distanceSquared(from) > radius * radius) {
      return;
    }
    double max = GolemVitals.maxHealth(golem);
    double health = golem.health();
    long now = System.currentTimeMillis();
    Long ready = fieldRepairReady.get(handle.id());
    if (health <= 0D || health >= max * config.masterworkFieldRepairThreshold || (ready != null && now < ready)) {
      return;
    }
    double perItem = MendingRules.repairPerItem(handle.body(), config, ownerLevel(handle));
    double wanted = Math.min(max - health, max * config.masterworkFieldRepairFraction);
    Id item = MendingRules.repairItem(handle.body());
    boolean creative = player.gameMode() == GameMode.CREATIVE;
    int needed = MendingRules.itemsFor(wanted, perItem);
    int using = creative ? needed : Math.min(needed, repairItems(player.inventory(), item));
    if (using <= 0) {
      return;
    }
    double healed = GolemVitals.heal(golem, Math.min(wanted, using * perItem), EntityRegainHealthEvent.Reason.CUSTOM);
    if (healed <= 0D) {
      return;
    }
    if (!creative) {
      takeRepairItems(player.inventory(), item, Math.min(using, MendingRules.itemsFor(healed, perItem)));
    }
    fieldRepairReady.put(handle.id(), now + config.masterworkFieldRepairCooldownSeconds * MILLIS_PER_SECOND);
    fieldRepairFx(player, golem, handle.body());
    GolemRepairXp.repaired(player, golem, healed);
  }

  /** The numbers the Command group perk text names. */
  public Map<String, String> fieldRepairValues() {
    Config config = getConfig();
    return Map.of(
        "threshold", Format.pc(config.masterworkFieldRepairThreshold, 0),
        "heal", Format.pc(config.masterworkFieldRepairFraction, 0),
        "radius", Format.f(config.masterworkFieldRepairRadius, 0),
        "cooldown", Format.duration(config.masterworkFieldRepairCooldownSeconds * MILLIS_PER_SECOND, 0));
  }

  void fieldRepairFx(PlayerRef player, MobRef golem, GolemBody body) {
    MendingRules.Remedy.of(MendingRules.repairItem(body)).ifPresentOrElse((MendingRules.Remedy remedy) -> mendFx(player, golem, remedy),
        () -> cue(golem, FxCue.of(GolemancyDeclarations.CUE_MEND), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.HEART, 3, 0D, golem.height() * 0.6D, 0D, 0.35D, 0D)
            .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.8F, 1.0F)));
  }

  /** Plain stacks of {@code type} in the storage and off-hand slots; golem items are never counted. */
  static int repairItems(PlayerInventoryRef inventory, Id type) {
    int total = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef stack = repairStack(inventory, slot, type);
      if (stack != null) {
        total += stack.amount();
      }
    }
    return total;
  }

  static void takeRepairItems(PlayerInventoryRef inventory, Id type, int amount) {
    int left = amount;
    for (int slot = 0; slot < inventory.size() && left > 0; slot++) {
      ItemRef stack = repairStack(inventory, slot, type);
      if (stack == null) {
        continue;
      }
      int taken = Math.min(left, stack.amount());
      left -= taken;
      inventory.setItem(slot, taken >= stack.amount() ? null : stack.copyWithAmount(stack.amount() - taken));
    }
  }

  private static ItemRef repairStack(PlayerInventoryRef inventory, int slot, Id type) {
    if (slot >= FIRST_ARMOR_SLOT && slot <= LAST_ARMOR_SLOT) {
      return null;
    }
    ItemRef stack = inventory.item(slot);
    return stack == null || stack.isEmpty() || !type.equals(stack.type()) || GolemItems.isGolemItem(stack) ? null : stack;
  }

  @Override
  protected void onRuntimeActivated() {
    GolemMend.Mender next = new Mender();
    mender = next;
    GolemMend.register(next);
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.copperIngotHeal = GolemancyRules.nonNegative(loadedConfig.copperIngotHeal);
    loadedConfig.snowBlockHeal = GolemancyRules.nonNegative(loadedConfig.snowBlockHeal);
    loadedConfig.boneMealHeal = GolemancyRules.nonNegative(loadedConfig.boneMealHeal);
    loadedConfig.ownerRegenAmount = GolemancyRules.nonNegative(loadedConfig.ownerRegenAmount);
    loadedConfig.ownerRegenRadius = GolemancyRules.nonNegative(loadedConfig.ownerRegenRadius);
    loadedConfig.homeRegenAmount = GolemancyRules.nonNegative(loadedConfig.homeRegenAmount);
    loadedConfig.homeRegenRadius = GolemancyRules.nonNegative(loadedConfig.homeRegenRadius);
    loadedConfig.regenIntervalSeconds = Math.max(1, loadedConfig.regenIntervalSeconds);
    loadedConfig.rebornResistanceSeconds = Math.max(0, loadedConfig.rebornResistanceSeconds);
    loadedConfig.rebornResistanceAmplifier = Math.max(0, Math.min(MendingRules.MAX_AMPLIFIER, loadedConfig.rebornResistanceAmplifier));
    loadedConfig.masterworkFieldRepairRadius = Math.min(MAX_FIELD_REPAIR_RADIUS, GolemancyRules.nonNegative(loadedConfig.masterworkFieldRepairRadius));
    loadedConfig.masterworkFieldRepairThreshold = Math.min(1D, GolemancyRules.nonNegative(loadedConfig.masterworkFieldRepairThreshold));
    loadedConfig.masterworkFieldRepairFraction = Math.min(1D, GolemancyRules.nonNegative(loadedConfig.masterworkFieldRepairFraction));
    loadedConfig.masterworkFieldRepairCooldownSeconds = Math.max(1, loadedConfig.masterworkFieldRepairCooldownSeconds);
  }

  int ownerLevel(GolemHandle handle) {
    return ownerEffectLevel(handle.owner());
  }

  boolean ownerOnline(GolemHandle handle) {
    return AdaptApi.players().find(handle.owner()).orElse(null) != null;
  }

  Optional<GolemRoster> roster(PlayerRef player) {
    PlayerProfile adaptPlayer = AdaptApi.players().find(player.uuid()).orElse(null);
    return adaptPlayer == null ? Optional.empty() : Optional.of(adaptPlayer.section(GolemRoster.section()));
  }

  Optional<GolemAnimusBinding> binding() {
    Skill<?> skill = getSkill();
    if (skill == null) {
      return Optional.empty();
    }
    for (Adaptation<?> sibling : skill.getAdaptations()) {
      if (sibling instanceof GolemAnimusBinding binding) {
        return Optional.of(binding);
      }
    }
    return Optional.empty();
  }

  void applyRebornBoon(MobRef golem, GolemSnapshot snapshot) {
    Config config = getConfig();
    golem.setWeathering(snapshot.copperStage(), snapshot.waxed());
    CopperCare.restored(golem, snapshot.copperStage());
    int ticks = config.rebornResistanceSeconds * TICKS_PER_SECOND;
    if (ticks > 0) {
      golem.addEffect(EffectInstance.of(RESISTANCE, ticks, config.rebornResistanceAmplifier));
    }
  }

  void mendFx(PlayerRef player, LivingRef target, MendingRules.Remedy remedy) {
    LayerPort.current().show(target, LayerSpec.of(GolemancyDeclarations.LAYER_PATCH).value(remedy.ordinal())
        .forTicks(PATCH_TICKS));
    cue(target, new FxCue(GolemancyDeclarations.CUE_MEND, FxArgs.builder().integer("remedy", remedy.ordinal()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.HEART, 3, 0D, target.height() * 0.6D, 0D, 0.35D, 0D)
        .burst(remedyParticle(remedy), 8, 0.35D)
        .sound(remedySound(remedy), 0.8F, 1.1F)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.6F));
  }

  void rebornFx(PlayerRef player, MobRef golem) {
    cue(golem, new FxCue(GolemancyDeclarations.CUE_REBORN, FxArgs.builder().number("height", golem.height()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .burst(Particles.END_ROD, 24, 0.5D)
            .burst(Particles.TOTEM, 16, 0.4D)
            .sound(Sounds.BLOCK_BEACON_POWER_SELECT, 0.6F, 1.4F)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8F, 1.2F));
  }

  void crumbleFx(PlayerRef player) {
    cue(player, new FxCue(GolemancyDeclarations.CUE_CORE_CRUMBLE, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 10, 0.3D)
            .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.5F, 1.4F));
  }

  void shatterFx(PlayerRef owner, Loc at) {
    cue(at, FxCue.of(GolemancyDeclarations.CUE_SHATTER), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 16, 0.5D)
            .burst(Particles.ASH, 12, 0.5D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.9F, 0.6F));
  }

  private boolean mendable(PlayerRef player, LivingRef target, MendingRules.Remedy remedy) {
    UUID playerId = player.uuid();
    if (remedy.body() == null) {
      return TragoulSkeletalServant.isServant(target) ? playerId.equals(TragoulSkeletalServant.getServantOwnerId(target))
          : GolemancyRuntime.handle(target).filter(handle -> handle.body() == GolemBody.BONE && playerId.equals(handle.owner())).isPresent();
    }
    return GolemancyRuntime.handle(target).filter(handle -> handle.body() == remedy.body() && playerId.equals(handle.owner())).isPresent();
  }

  private void mend(PlayerInteractEntityEvent e, PlayerRef player, LivingRef target, MendingRules.Remedy remedy) {
    int level = getActiveLevel(player);
    if (level < 1) {
      return;
    }
    e.setCancelled(true);
    if (GolemVitals.fullHealth(target)) {
      warn(player, Text.key("adapt.golemancy.mending.full_health"));
      return;
    }
    double healed = GolemVitals.heal(target, MendingRules.healAmount(remedy.base(getConfig()), getConfig().healBonusByLevel, level), EntityRegainHealthEvent.Reason.CUSTOM);
    if (healed <= 0D) {
      return;
    }
    if (player.gameMode() != GameMode.CREATIVE) {
      consumeOne(player.inventory(), e.hand());
    }
    mendFx(player, target, remedy);
    Mutations.landed(this, player);
    if (remedy.body() != null) {
      GolemRepairXp.repaired(player, target, healed);
    }
  }

  private void rebuild(PlayerRef player, MobRef golem, ItemRef held) {
    if (!MendingRules.withinReach(player.eyeLocation().position(), golem.boundingBox())) {
      return;
    }
    PackedGolem item = GolemItems.packedGolemOf(held).orElse(null);
    GolemSnapshot snapshot = item == null ? null : GolemSnapshot.fromJson(item.state())
        .filter(read -> read.id().equals(item.golemId()) && read.owner().equals(item.owner()))
        .orElse(null);
    Rebuild rebuild = new Rebuild(player, golem, item, snapshot, GolemancyRuntime.registry().orElse(null), getActiveLevel(player));
    RebuildVerdict verdict = MendingRules.rebuildVerdict(assess(rebuild));
    switch (verdict) {
      case READY -> reborn(rebuild);
      case VOID -> crumble(player, held);
      default -> deny(player, verdict, snapshot);
    }
  }

  private RebuildCheck assess(Rebuild rebuild) {
    PlayerRef player = rebuild.player();
    MobRef golem = rebuild.golem();
    PackedGolem item = rebuild.item();
    GolemSnapshot snapshot = rebuild.snapshot();
    GolemRegistry registry = rebuild.registry();
    UUID playerId = player.uuid();
    GolemAnimusBinding binding = binding().orElse(null);
    Optional<GolemRoster> roster = registry == null || binding == null ? Optional.empty() : roster(player);
    Optional<GolemRoster.GolemEntry> entry = item == null ? Optional.empty() : roster.flatMap(known -> known.golem(item.golemId()));
    GolemRegistry.BindBlock block = registry == null || snapshot == null ? null : registry.restoreBlock(golem, snapshot).orElse(null);
    GolemBody body = snapshot == null ? GolemBody.of(golem).orElseThrow() : snapshot.body();
    boolean exclusive = binding != null && binding.builderExclusive(golem, playerId, System.currentTimeMillis());
    boolean bodyUnlocked = binding != null && binding.bodyUnlocked(player, body);
    Loc at = golem.location();
    return new RebuildCheck(snapshot != null, item != null && playerId.equals(item.owner()), roster.isPresent(),
        entry.map(GolemRoster.GolemEntry::status).orElse(null), entry.filter(known -> known.holds(item.state())).isPresent(), rebuild.level(),
        getConfig().shatterLevel, block, GolemAnimusBinding.playerCreated(golem), binding != null && binding.villageGolemsAllowed(), exclusive,
        bodyUnlocked, canInteract(player, at) && canBlockPlace(player, at));
  }

  /** Lets {@code relocate} choose where a fallen golem's Shattered Core drops; it must stay in the golem's world. */
  public static void onCoreDrop(BiFunction<GolemHandle, Loc, Loc> relocate) {
    CORE_DROPS.addIfAbsent(Objects.requireNonNull(relocate));
  }

  public static void clearCoreDrop(BiFunction<GolemHandle, Loc, Loc> relocate) {
    CORE_DROPS.remove(relocate);
  }

  /**
   * Respawns the owner's shattered golem at {@code at} at full health, as the rebuild ritual does without a body to rebuild
   * on. {@code snapshot} must be the state its Shattered Core holds; the old core is void afterwards. Runs on the thread
   * that owns {@code at}; null when the roster no longer holds that shattered golem or the spot refuses it.
   */
  public @Nullable MobRef revive(PlayerRef owner, GolemSnapshot snapshot, Loc at) {
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (registry == null || !owner.uuid().equals(snapshot.owner()) || registry.awakenBlock(at, snapshot).isPresent()) {
      return null;
    }
    PackedGolem item = new PackedGolem(snapshot.id(), owner.uuid(), snapshot.toJson());
    Optional<GolemHandle> handle;
    try {
      handle = registry.awaken(owner, at, new GolemRegistry.Restore(item, GolemRoster.Status.SHATTERED), (MobRef body) -> {
      });
    } catch (RuntimeException failure) {
      AdaptApi.log().error("Golem Mending could not revive golem " + snapshot.id() + " for " + owner.name() + ".", failure);
      return null;
    }
    if (handle.isEmpty()) {
      return null;
    }
    handle.get().restoreFullHealth();
    return handle.get().entity();
  }

  private void reborn(Rebuild rebuild) {
    PlayerRef player = rebuild.player();
    MobRef golem = rebuild.golem();
    GolemSnapshot snapshot = rebuild.snapshot();
    Optional<GolemHandle> handle;
    try {
      handle = rebuild.registry().restore(player, golem, new GolemRegistry.Restore(rebuild.item(), GolemRoster.Status.SHATTERED));
    } catch (RuntimeException failure) {
      AdaptApi.log().error("Golem Mending could not rebuild golem " + snapshot.id() + " for " + player.name() + "; its Shattered Core was kept.", failure);
      warn(player, Text.key("adapt.golemancy.binding.interrupted"));
      return;
    }
    PlayerInventoryRef inventory = player.inventory();
    if (handle.isEmpty()) {
      crumble(player, inventory.mainHand());
      return;
    }
    if (GolemancyRules.unlocked(rebuild.level(), getConfig().rebornLevel)) {
      applyRebornBoon(golem, snapshot);
    }
    handle.get().restoreFullHealth();
    decrementItemstack(inventory.mainHand(), player);
    player.saveData();
    rebornFx(player, golem);
    notify(player, Text.key("adapt.golemancy.mending.reborn").withMarkup("body", String.valueOf(snapshot.body().displayName().resolve())));
  }

  private void crumble(PlayerRef player, ItemRef held) {
    decrementItemstack(held, player);
    crumbleFx(player);
    warn(player, Text.key("adapt.golemancy.mending.void"));
  }

  private void deny(PlayerRef player, RebuildVerdict verdict, GolemSnapshot snapshot) {
    String body = snapshot == null ? "" : snapshot.body().displayName().resolve();
    switch (verdict) {
      case READY, VOID -> {
      }
      case UNREADABLE -> warn(player, Text.key("adapt.golemancy.mending.unreadable"));
      case NOT_OWNER -> warn(player, Text.key("adapt.golemancy.mending.not_owner"));
      case UNAVAILABLE -> warn(player, Text.key("adapt.golemancy.binding.unavailable"));
      case LOCKED -> warn(player, Text.key("adapt.golemancy.mending.locked").withMarkup("level", String.valueOf(getConfig().shatterLevel)));
      case ALREADY_BOUND -> warn(player, Text.key("adapt.golemancy.binding.already_bound"));
      case BODY_MISMATCH -> warn(player, Text.key("adapt.golemancy.mending.wrong_body").withMarkup("body", String.valueOf(body)));
      case VILLAGE_GOLEM -> warn(player, Text.key("adapt.golemancy.binding.village"));
      case NOT_BUILDER -> warn(player, Text.key("adapt.golemancy.binding.builder"));
      case BODY_LOCKED -> warn(player, Text.key("adapt.golemancy.binding.body_locked").withMarkup("body", String.valueOf(body)));
      case CORE_NOT_ALLOWED -> warn(player, GolemFit.coreRefusal(snapshot.body(), snapshot.primaryCore()));
      case PROTECTED -> warn(player, Text.key("adapt.golemancy.binding.protected"));
      case CHUNK_CAP -> warn(player, Text.key("adapt.golemancy.binding.chunk_cap").withMarkup("count", String.valueOf(GolemancyRuntime.settings().maxBoundGolemsPerChunk())));
    }
  }

  /** The level that makes a fallen golem leave a Shattered Core. */
  public int shatterLevel() {
    return getConfig().shatterLevel;
  }

  /** The bodies that leave a Shattered Core and can be rebuilt from one. */
  public static Set<GolemBody> shatteringBodies() {
    Set<GolemBody> bodies = EnumSet.noneOf(GolemBody.class);
    for (GolemBody body : GolemBody.values()) {
      if (MendingRules.leavesCore(body)) {
        bodies.add(body);
      }
    }
    return bodies;
  }

  private static boolean rebuildable(MobRef golem) {
    return GolemBody.of(golem).filter(MendingRules::leavesCore).isPresent();
  }

  private static void consumeOne(PlayerInventoryRef inventory, Hand hand) {
    ItemRef held = inventory.hand(hand);
    if (held.isEmpty()) {
      return;
    }
    if (held.amount() > 1) {
      held.setAmount(held.amount() - 1);
      inventory.setHand(hand, held);
    } else {
      inventory.setHand(hand, AdaptApi.platform().host().items().empty());
    }
  }

  private static ParticleSpec remedyParticle(MendingRules.Remedy remedy) {
    return switch (remedy) {
      case COPPER_INGOT -> Particles.WAX_ON;
      case SNOW_BLOCK -> Particles.SNOWFLAKE;
      case BONE_MEAL -> Particles.VILLAGER_HAPPY;
    };
  }

  private static Id remedySound(MendingRules.Remedy remedy) {
    return switch (remedy) {
      case COPPER_INGOT -> Sounds.BLOCK_COPPER_PLACE;
      case SNOW_BLOCK -> Sounds.BLOCK_SNOW_PLACE;
      case BONE_MEAL -> Sounds.ITEM_BONE_MEAL_USE;
    };
  }

  private static void notify(PlayerRef player, Text key) {
    AdaptApi.scheduler().runEntity(player, () -> HudStatus.show(player, TextFormat.AQUA + key.resolve()));
  }

  private static void warn(PlayerRef player, Text key) {
    AdaptApi.scheduler().runEntity(player, () -> HudStatus.show(player, TextFormat.RED + key.resolve()));
  }

  private record PendingRepair(double bonus, long until) {
  }

  private record Rebuild(PlayerRef player, MobRef golem, PackedGolem item, GolemSnapshot snapshot, GolemRegistry registry, int level) {
  }

  private final class Mender implements GolemMend.Mender {
    @Override
    public long regenIntervalMillis() {
      return Math.max(1, getConfig().regenIntervalSeconds) * MILLIS_PER_SECOND;
    }

    @Override
    public double regen(GolemHandle handle, GolemMend.RegenSenses senses) {
      double reach = GolemLoans.strength(GolemMending.this, handle.owner());
      boolean idle = senses.idle() || GolemancySupport.ownerMasterworked(GolemMending.this, handle.owner());
      GolemMend.RegenSenses reached = reach > 1D || idle != senses.idle()
          ? new GolemMend.RegenSenses(reach > 1D ? senses.ownerDistance() / reach : senses.ownerDistance(), senses.homeDistance(), idle)
          : senses;
      return MendingRules.regen(getConfig(), ownerLevel(handle), reached);
    }

    @Override
    public Loc coreDrop(GolemHandle handle, Loc at) {
      Loc chosen = at;
      for (BiFunction<GolemHandle, Loc, Loc> relocate : CORE_DROPS) {
        Loc next = relocate.apply(handle, chosen);
        if (next != null) {
          chosen = next;
        }
      }
      return chosen;
    }

    @Override
    public double regenFor(LivingRef entity, PlayerRef owner) {
      Loc at = entity.location();
      Loc ownerAt = owner.location();
      double distance = at == null || ownerAt == null || !at.sameWorld(ownerAt) ? Double.POSITIVE_INFINITY : Math.sqrt(at.distanceSquared(ownerAt));
      return MendingRules.regen(getConfig(), ownerEffectLevel(owner.uuid()), new GolemMend.RegenSenses(distance, Double.POSITIVE_INFINITY, false));
    }

    @Override
    public boolean shatters(GolemHandle handle) {
      return MendingRules.shatters(handle.body(), handle.isValidated(), ownerOnline(handle), ownerLevel(handle), getConfig().shatterLevel);
    }

    @Override
    public void shattered(GolemHandle handle, Loc at) {
      shatterFx(AdaptApi.platform().host().player(handle.owner()), at);
      PlayerProfile owner = AdaptApi.players().find(handle.owner()).orElse(null);
      if (owner != null) {
        warn(owner.player(), Text.key("adapt.golemancy.mending.shattered").withMarkup("body", String.valueOf(handle.body().displayName().resolve())));
      }
    }
  }

  @ConfigDescription("Heal your golems with copper ingots, snow blocks and bone meal, let them mend near you and at home, and rebuild fallen golems from their Shattered Core.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Fraction added to every heal you give your golems and servants with items, by Golem Mending level from level 1 upward. 0.2 heals 20% more; an iron ingot on a bound iron golem gains this fraction of the vanilla 25.", impact = "Higher values make item heals stronger.")
    List<Double> healBonusByLevel = new ArrayList<>(List.of(0.2, 0.4, 0.6, 0.8, 1.0));
    @ConfigDoc(value = "Health a copper ingot restores to your bound copper golem before the level bonus. Values below 0 load as 0.", impact = "Higher values make copper ingots heal more.")
    double copperIngotHeal = 4;
    @ConfigDoc(value = "Health a snow block restores to your bound frost golem before the level bonus. Values below 0 load as 0.", impact = "Higher values make snow blocks heal more.")
    double snowBlockHeal = 2;
    @ConfigDoc(value = "Health bone meal restores to your TragOul skeletal servant before the level bonus. Values below 0 load as 0.", impact = "Higher values make bone meal heal more.")
    double boneMealHeal = 2;
    @ConfigDoc(value = "Golem Mending level at which your awake golems regenerate while you are near them.", impact = "Lower values unlock regeneration near you sooner.")
    int ownerRegenLevel = 2;
    @ConfigDoc(value = "Health your golems regenerate each regenIntervalSeconds while they are within ownerRegenRadius blocks of you. Values below 0 load as 0.", impact = "Higher values heal golems near you faster.")
    double ownerRegenAmount = 0.5;
    @ConfigDoc(value = "Blocks from you, in the same world, within which your golems regenerate. Values below 0 load as 0.", impact = "Higher values let golems farther from you regenerate.")
    double ownerRegenRadius = 16;
    @ConfigDoc(value = "Golem Mending level at which your idle golems regenerate at home.", impact = "Lower values unlock regeneration at home sooner.")
    int homeRegenLevel = 3;
    @ConfigDoc(value = "Health your golems regenerate each regenIntervalSeconds while they are idle, with no job and no target, within homeRegenRadius blocks of their home. When both regenerations apply, only the larger one heals. Values below 0 load as 0.", impact = "Higher values heal idle golems at home faster.")
    double homeRegenAmount = 1.0;
    @ConfigDoc(value = "Blocks from its home within which an idle golem regenerates. Values below 0 load as 0.", impact = "Higher values let idle golems regenerate farther from home.")
    double homeRegenRadius = 4;
    @ConfigDoc(value = "Seconds between regeneration heals. Values below 1 load as 1.", impact = "Lower values make regeneration heal more often.")
    int regenIntervalSeconds = 5;
    @ConfigDoc(value = "Golem Mending level at which your bound golems leave a Shattered Core when they die while you are online.", impact = "Lower values unlock the Shattered Core sooner.")
    int shatterLevel = 4;
    @ConfigDoc(value = "Golem Mending level at which a golem rebuilt from its Shattered Core keeps its copper oxidation stage and wax and gains Resistance.", impact = "Lower values unlock the reborn bonus sooner.")
    int rebornLevel = 5;
    @ConfigDoc(value = "Seconds of Resistance a golem rebuilt from its Shattered Core gains at rebornLevel. Values below 0 load as 0, which gives none.", impact = "Higher values protect reborn golems longer.")
    int rebornResistanceSeconds = 10;
    @ConfigDoc(value = "Amplifier of the Resistance a reborn golem gains, where 0 is Resistance I and 1 is Resistance II. Values load between 0 and 255.", impact = "Higher values make reborn golems take less damage.")
    int rebornResistanceAmplifier = 1;
    @ConfigDoc(value = "Masterwork: blocks from you within which a golem gets Field Repair while you have the Command masterwork group, from 0 to 64.", impact = "Higher values repair golems farther from you.")
    double masterworkFieldRepairRadius = 16;
    @ConfigDoc(value = "Masterwork: fraction of its maximum health a golem must drop below for Field Repair, from 0 to 1. 0.3 is 30%.", impact = "Higher values repair golems sooner in a fight.")
    double masterworkFieldRepairThreshold = 0.30;
    @ConfigDoc(value = "Masterwork: fraction of its maximum health Field Repair heals at once, from 0 to 1, paid with the repair items you carry at their usual heal per item. 0.4 is 40%.", impact = "Higher values heal more per repair and use more items.")
    double masterworkFieldRepairFraction = 0.40;
    @ConfigDoc(value = "Masterwork: seconds before the same golem can get Field Repair again. Values below 1 load as 1.", impact = "Lower values let one golem be repaired more often.")
    int masterworkFieldRepairCooldownSeconds = 30;

    public Config() {
      costFactor = 0.5;
      initialCost = 1;
      baseCost = 2;
      requires = new ArrayList<>(List.of("adapt:golem/animus_binding@1"));
    }
  }
}
