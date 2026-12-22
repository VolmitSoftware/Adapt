package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.FieldVolumeRig;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Golemancy leading Chronos, second ability: a golem you tell to hold, or a Guardian working a Guard Node, projects a
 * still field. Hostile mobs inside crawl, their shots slow to a hang and drop, bosses and players only feel a light
 * slow, and a boss's own shots fly on untouched.
 */
public final class StillSentry extends PairAbility<StillSentry.Config> {
  private static final String SLOT_MOVE = "still_sentry_move";
  private static final String SLOT_ATTACK = "still_sentry_attack";
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");
  private static final int CUE_MILLIS = 1000;
  private static final int PACK_MILLIS = 5000;
  private static final int PACK_TICKS = 100;
  private static final int CUE_TICKS = 24;

  private final Golems.Cooldowns cues = new Golems.Cooldowns();
  private final Golems.Cooldowns packs = new Golems.Cooldowns();
  private final Golems.Cooldowns stalled = new Golems.Cooldowns();

  public StillSentry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().slowByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    cues.clear();
    packs.clear();
    stalled.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Loc here = owner.location();
    List<GolemHandle> holders = Golems.near(owner.uuid(), here, getConfig().ownerRange, (GolemHandle h) -> holds(owner, h)).stream()
        .sorted(Comparator.comparingDouble((GolemHandle h) -> h.entity().location().distanceSquared(here)))
        .limit(Math.max(0, byLevel(getConfig().golemsByLevel, use.level())))
        .toList();
    for (GolemHandle golem : holders) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> field(owner, body, use.level()));
    }
    return holders.isEmpty() ? Outcome.MISSED : Outcome.QUIET;
  }

  /** A golem on Hold, or a Guardian working while one of the owner's Guard Nodes stands near it. */
  private boolean holds(PlayerRef owner, GolemHandle golem) {
    GolemMode mode = golem.state().mode();
    if (mode == GolemMode.STAY) {
      return true;
    }
    return mode == GolemMode.WORK && Golems.runs(golem, GolemCoreType.GUARDIAN) && guardNodeNear(owner, golem.entity().location());
  }

  private boolean guardNodeNear(PlayerRef owner, Loc at) {
    NodeService service = GolemancyRuntime.nodes().orElse(null);
    if (service == null) {
      return false;
    }
    for (NodeIndex.Entry entry : service.index().near(at.world().uid(), at.x(), at.y(), at.z(), getConfig().guardNodeReach)) {
      if (entry.record().type() == NodeType.GUARD && owner.uuid().equals(entry.record().owner())) {
        return true;
      }
    }
    return false;
  }

  /** One field tick of one golem, on its own thread. */
  private void field(PlayerRef owner, MobRef body, int level) {
    if (!body.isValid() || body.isDead()) {
      return;
    }
    Loc center = body.location();
    WorldRef world = center.world();
    double radius = byLevel(getConfig().radiusByLevel, level);
    double slow = byLevel(getConfig().slowByLevel, level);
    for (EntityRef nearby : world.nearbyEntities(center.position(), radius, radius, radius)) {
      if (nearby == body || nearby.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      if (nearby instanceof ProjectileRef projectile) {
        stall(owner, projectile);
      } else if (nearby instanceof LivingRef living) {
        slowDown(owner, living, slow);
      }
    }
    show(owner, body, center, radius);
  }

  private void slowDown(PlayerRef owner, LivingRef living, double slow) {
    if (living.isDead() || !living.isValid() || living.has(EntityTrait.ARMOR_STAND) || Golems.of(living).isPresent()
        || TargetRules.isAlly(owner, living)) {
      return;
    }
    if (living instanceof PlayerRef player) {
      if (TargetRules.harmable(this, owner, player)) {
        player.addEffect(EffectInstance.of(SLOWNESS, getConfig().refreshTicks, getConfig().playerSlowAmplifier).withAmbient(true));
      }
      return;
    }
    if ((!living.has(EntityTrait.MONSTER) && !living.has(EntityTrait.ENEMY)) || !TargetRules.harmable(this, owner, living)) {
      return;
    }
    slowMob(living, boss(living) ? getConfig().bossSlow : slow);
  }

  /** Slower ticks where entities tick for real, else slower walking and swinging. */
  private void slowMob(LivingRef mob, double slow) {
    int ticks = getConfig().refreshTicks;
    if (ChronosTime.real() && TimePort.current().scale(mob, Math.max(0D, 1D - slow), ticks)) {
      mob.addEffect(EffectInstance.of(AdaptIds.Effects.SLOWED_TIME, ticks, 0).withAmbient(true));
      return;
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    String key = getId().toString();
    attributes.applyTimed(mob, key, SLOT_MOVE, Attributes.MOVEMENT_SPEED, -slow, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    attributes.applyTimed(mob, key, SLOT_ATTACK, Attributes.ATTACK_SPEED, -slow, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
  }

  private boolean boss(LivingRef living) {
    return living.has(EntityTrait.BOSS) || getConfig().bossTypes.contains(living.type().toString());
  }

  /** A hostile mob's shot entering the field loses most of its speed and drops; boss shots and player shots fly on. */
  private void stall(PlayerRef owner, ProjectileRef projectile) {
    EntityRef shooter = projectile.shooter();
    if (!(shooter instanceof LivingRef hostile) || shooter instanceof PlayerRef || Golems.of(hostile).isPresent()
        || (!hostile.has(EntityTrait.MONSTER) && !hostile.has(EntityTrait.ENEMY)) || boss(hostile)
        || getConfig().bossProjectiles.contains(projectile.type().toString())
        || !TargetRules.harmable(this, owner, hostile)
        || !stalled.take(projectile.uuid(), System.currentTimeMillis(), getConfig().stallMillis)) {
      return;
    }
    if (!ChronosStasisField.dampProjectile(projectile, 1D - getConfig().projectileDamp, getConfig().dropTicks)) {
      return;
    }
    cue(projectile.location(), new FxCue(GolemancyDeclarations.CUE_STILL_SENTRY, FxArgs.builder().flag("stall", true).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.8F), 4, 0D, 0D, 0D, 0.15D, 0D).sound(CHIME, 0.4F, 1.6F));
  }

  private void show(PlayerRef owner, MobRef body, Loc center, double radius) {
    long now = System.currentTimeMillis();
    if (cues.take(body.uuid(), now, CUE_MILLIS)) {
      cue(center, new FxCue(GolemancyDeclarations.CUE_STILL_SENTRY, FxArgs.builder().number("radius", radius)
              .number("height", radius).color("tint", SkillMaterial.CHRONOS_SAND).integer("ticks", CUE_TICKS).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
            fx.ring(Particles.dust(SkillMaterial.CHRONOS_SAND, 1F), radius, Math.max(12, (int) (radius * 6D)), 0.1D);
            FieldVolumeRig.fill(fx, Particles.dust(SkillMaterial.CHRONOS_SAND, 0.7F), radius, 0.3D, 4);
          });
    }
    if (packs.take(body.uuid(), now, PACK_MILLIS)) {
      FieldVolumeRig.pack(this, center, FxKind.AESTHETIC, owner,
          PackLook.sized(PackLook.VEIL_SMALL, PackLook.VEIL, PackLook.VEIL_LARGE, radius), null, SkillMaterial.CHRONOS_SAND,
          FieldSpec.Shape.DOME, radius, radius, PACK_TICKS);
    }
  }

  @ConfigDescription("Golems on Hold, and Guardians on Guard Nodes, project a still field that slows hostile mobs and stalls their shots.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of a golem's field in blocks at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {5D, 6D, 8D};
    @ConfigDoc(value = "Share of a hostile mob's speed and attack rate the field takes at levels 1, 2 and 3.", impact = "Higher values slow mobs more.")
    double[] slowByLevel = {0.40D, 0.55D, 0.70D};
    @ConfigDoc(value = "Most golems that project a field at once at levels 1, 2 and 3.", impact = "Higher values let more golems hold ground.")
    int[] golemsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of a hostile shot's speed the field takes when it enters.", impact = "Higher values stall shots harder.")
    double projectileDamp = 0.9D;
    @ConfigDoc(value = "Ticks after entering the field before a stalled shot drops.", impact = "Higher values let a shot hang longer.")
    int dropTicks = 20;
    @ConfigDoc(value = "Milliseconds a stalled shot is left alone before the field may stall it again.", impact = "Higher values stop a shot being stalled twice.")
    long stallMillis = 5000L;
    @ConfigDoc(value = "Blocks from you within which a golem projects its field.", impact = "Higher values keep fields up while you are farther away.")
    double ownerRange = 48D;
    @ConfigDoc(value = "Blocks from a working Guardian within which one of your Guard Nodes lets it project a field.", impact = "Higher values count Guard Nodes farther from the golem.")
    double guardNodeReach = 24D;
    @ConfigDoc(value = "Share of speed and attack rate the field takes from boss creatures.", impact = "Higher values slow bosses more.")
    double bossSlow = 0.15D;
    @ConfigDoc(value = "Creature types treated as bosses by the field.", impact = "Add a type to give it the light boss slow.")
    List<String> bossTypes = new ArrayList<>(List.of("minecraft:wither", "minecraft:warden", "minecraft:ender_dragon",
        "minecraft:elder_guardian"));
    @ConfigDoc(value = "Projectile types the field never touches, the shots of bosses.", impact = "Add a type to let it pass the field.")
    List<String> bossProjectiles = new ArrayList<>(List.of("minecraft:wither_skull", "minecraft:dragon_fireball"));
    @ConfigDoc(value = "Slowness level enemy players inside the field get, 0 for Slowness I.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 0;
    @ConfigDoc(value = "Ticks a slow lasts before the field refreshes it.", impact = "Higher values keep the slow on longer after a mob leaves.")
    int refreshTicks = 12;
  }
}
