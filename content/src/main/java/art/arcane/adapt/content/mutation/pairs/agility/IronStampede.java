package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Golemancy, third ability: while you sprint, the combat golems following you run at your speed and
 * strike every hostile creature they pass, once per golem every few seconds.
 */
public final class IronStampede extends PairAbility<IronStampede.Config> {
  private static final Id CUE = Id.adapt("agility/iron_stampede");
  private static final String SLOT = "iron-stampede";
  private static final long PULSE_MILLIS = 250L;
  private static final long PULSE_TICKS = PULSE_MILLIS / 50L;
  private static final int FOOTFALL_PULSES = 4;
  private final Map<UUID, Run> runs = playerState();
  private final Set<UUID> escorting = ConcurrentHashMap.newKeySet();

  public IronStampede(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_horse_armor"));
    setInterval(PULSE_MILLIS);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().strikeTicks * 50L, 0), 3);
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
    runs.keySet().removeIf((UUID id) -> {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null && player.isOnline()) {
        return false;
      }
      release(runs.get(id));
      return true;
    });
  }

  private void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    long now = AgilityMoves.now();
    Run run = runs.computeIfAbsent(player.uuid(), (UUID id) -> new Run());
    if (level > 0 && player.isSprinting()) {
      run.lastSprint = now;
    }
    if (level <= 0 || !requirementsMet(player) || now - run.lastSprint > getConfig().graceTicks) {
      release(run);
      return;
    }
    List<GolemHandle> escorts = CombatGolems.following(player, getConfig().rangeBlocks);
    int most = (int) byLevel(getConfig().golemsByLevel, level);
    if (escorts.size() > most) {
      escorts = escorts.subList(0, most);
    }
    Map<UUID, MobRef> held = new HashMap<>();
    for (GolemHandle golem : escorts) {
      held.put(golem.entity().uuid(), golem.entity());
    }
    run.escorts.keySet().removeIf((UUID id) -> {
      boolean gone = !held.containsKey(id);
      if (gone) {
        free(run.escorts.get(id));
      }
      return gone;
    });
    run.pulses++;
    int order = 0;
    for (GolemHandle golem : escorts) {
      MobRef body = golem.entity();
      run.escorts.put(body.uuid(), body);
      escorting.add(body.uuid());
      pace(player, body);
      strike(player, body, run, level, now);
      if (run.pulses % FOOTFALL_PULSES == 0 && order++ < Signature.ACCENT_CAP) {
        cue(body, new FxCue(CUE, FxArgs.builder().flag("strike", false).number("height", body.height()).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.5F, 1.2F));
      }
    }
  }

  /** A timed speed modifier that brings the golem's pace up to the runner's. */
  private void pace(PlayerRef player, MobRef body) {
    Config config = getConfig();
    double runner = player.attributeValue(Attributes.MOVEMENT_SPEED) * config.runnerBlocksPerSpeed;
    double golem = body.attributeBase(Attributes.MOVEMENT_SPEED) * config.mobBlocksPerSpeed;
    if (golem <= 0D || runner <= golem) {
      free(body);
      return;
    }
    AdaptAttributeService.get().applyTimed(body, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, runner / golem - 1D,
        AttributeOperation.ADD_MULTIPLIED_BASE, PULSE_TICKS * 2L);
  }

  private void strike(PlayerRef player, MobRef body, Run run, int level, long now) {
    Config config = getConfig();
    Map<UUID, Long> ledger = run.struck.computeIfAbsent(body.uuid(), (UUID id) -> new HashMap<>());
    ledger.values().removeIf((Long at) -> now - at >= config.strikeTicks);
    double reach = config.strikeBlocks;
    for (EntityRef near : body.nearbyEntities(reach, reach, reach)) {
      if (!(near instanceof LivingRef victim) || ledger.containsKey(victim.uuid()) || !strikeable(player, victim)) {
        continue;
      }
      ledger.put(victim.uuid(), now);
      double damage = body.attributeValue(Attributes.ATTACK_DAMAGE) * (1D + byLevel(config.damageBonusByLevel, level));
      Vec3 aside = body.location().position().subtract(victim.location().position()).withY(0D);
      Vec3 push = aside.lengthSquared() < 1.0E-6D ? Vec3.ZERO : aside.normalize().multiply(-config.knockback);
      victim.damage(damage, body);
      victim.setVelocity(push.withY(config.knockLift));
      cue(victim, new FxCue(CUE, FxArgs.builder().flag("strike", true).number("dx", push.x()).number("dz", push.z())
          .number("height", victim.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.6F, 1.1F));
      addStat(player, "agility.iron_stampede.strikes", 1);
    }
  }

  /** Hostile mobs, and players where PvP allows; never pets, villagers, golems or passive mobs. */
  private boolean strikeable(PlayerRef player, LivingRef victim) {
    if (victim.isDead() || !victim.isValid() || victim.uuid().equals(player.uuid())
        || !TargetRules.harmable(this, player, victim) || getActiveDamageLevel(player, victim) <= 0) {
      return false;
    }
    return victim instanceof PlayerRef
        || (victim instanceof MobRef && (victim.has(EntityTrait.ENEMY) || victim.has(EntityTrait.MONSTER))
        && !TargetRules.claimed(victim));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.FALL && escorting.contains(e.entity().uuid())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(runs.remove(e.player().uuid()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    release(runs.remove(e.player().uuid()));
  }

  private void free(MobRef body) {
    if (body != null) {
      escorting.remove(body.uuid());
      AdaptAttributeService.get().remove(body, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED);
    }
  }

  private void release(Run run) {
    if (run == null) {
      return;
    }
    for (MobRef body : new ArrayList<>(run.escorts.values())) {
      free(body);
    }
    run.escorts.clear();
    run.struck.clear();
  }

  private static final class Run {
    final Map<UUID, MobRef> escorts = new HashMap<>();
    final Map<UUID, Map<UUID, Long>> struck = new HashMap<>();
    long lastSprint = Long.MIN_VALUE / 2;
    int pulses;
  }

  @ConfigDescription("While you sprint, your following combat golems run at your speed beside you and strike the hostile creatures they pass.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most golems that run with you at levels 1, 2 and 3.", impact = "Higher values bring a bigger line.")
    int[] golemsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Extra damage of each strike over the golem's own attack at levels 1, 2 and 3, as a share.", impact = "Higher values make the strikes hit harder.")
    double[] damageBonusByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "How far from you a following golem can be and still run with you, in blocks.", impact = "Higher values gather golems from farther away.")
    double rangeBlocks = 24D;
    @ConfigDoc(value = "How close a creature must come to an escorting golem to be struck, in blocks.", impact = "Higher values strike creatures farther from the line.")
    double strikeBlocks = 3D;
    @ConfigDoc(value = "Ticks before the same golem strikes the same creature again.", impact = "Lower values let golems strike the same creature more often.")
    long strikeTicks = 60L;
    @ConfigDoc(value = "Ticks the escort keeps running after you stop sprinting.", impact = "Higher values keep the charge going longer.")
    long graceTicks = 40L;
    @ConfigDoc(value = "Sideways speed of the knock aside, in blocks per tick.", impact = "Higher values throw creatures farther.")
    double knockback = 0.8D;
    @ConfigDoc(value = "Upward speed of the knock aside, in blocks per tick.", impact = "Higher values lift creatures higher.")
    double knockLift = 0.3D;
    @ConfigDoc(value = "Blocks per second a player covers for each point of movement speed.", impact = "Used to match golem pace to yours; change only with a different base speed.")
    double runnerBlocksPerSpeed = 43.17D;
    @ConfigDoc(value = "Blocks per second a mob covers for each point of movement speed.", impact = "Higher values make golems count as faster, so they get less boost.")
    double mobBlocksPerSpeed = 20D;
  }
}
