package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Taming, second ability: a mob you throw with Grapple turns your pets on it, their first bites harder. */
public final class TossedToThePack extends HurlAbility<TossedToThePack.Config> {
  static final Rgb ZOMBIE_SKIN = Rgb.of(0x5E7A4E);
  static final Rgb BONE = Rgb.of(0xD8D4C8);
  static final Rgb CREEPER_SKIN = Rgb.of(0x5DA84A);
  static final Rgb SPIDER_HIDE = Rgb.of(0x3A302C);
  static final Rgb RAW_FLESH = Rgb.of(0x8A3A2E);
  private final Map<UUID, Bite> bites = new ConcurrentHashMap<>();

  public TossedToThePack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().biteBonusByLevel, level), 0), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    List<LivingRef> pets = UnarmedKit.pets(player, player.location(), getConfig().petRadius, UnarmedKit.MAX_CREATURES);
    long now = System.currentTimeMillis();
    bites.values().removeIf((Bite old) -> old.until() < now);
    long until = now + getConfig().biteMillis;
    double bonus = byLevel(getConfig().biteBonusByLevel, use.level());
    int index = 0;
    for (LivingRef pet : pets) {
      if (pet instanceof MobRef mob) {
        mob.setTarget(target);
      }
      Vec3 ahead = target.location().position().subtract(pet.location().position());
      Vec3 behind = flat(ahead).multiply(-0.3D);
      Fx.cue(this, pet.location(), new FxCue(UnarmedDeclarations.cue("pack_lunge"), FxArgs.builder()
              .vector("direction", ahead).id("species", pet.type()).integer("index", index++).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items()
              .blockState(Id.minecraft("dirt"))), 4, behind.x(), 0.1D, behind.z(), 0.15D, 0.05D));
      bites.put(pet.uuid(), new Bite(target.uuid(), bonus, until, player));
    }
    return pets.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void bite(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damager() == null) {
      return;
    }
    Bite bite = bites.get(e.damager().uuid());
    if (bite == null || !bite.target().equals(e.entity().uuid())) {
      return;
    }
    bites.remove(e.damager().uuid());
    if (System.currentTimeMillis() <= bite.until()) {
      e.setDamage(e.damage() * (1D + bite.bonus()));
      EntityRef pet = e.damager();
      Fx.cue(this, FxAnchors.contact(e.entity(), pet.location()), new FxCue(UnarmedDeclarations.cue("pack_bite"),
              FxArgs.builder().vector("direction", e.entity().location().position().subtract(pet.location().position()))
                  .color("tint", skin(e.entity().type())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, bite.owner(),
          (FxEmitter fx) -> fx.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.1D, 0.1D));
    }
  }

  /** The colour of the outside of a creature of {@code type}, for the flecks a bite takes off it. */
  static Rgb skin(Id type) {
    String path = type.path();
    if (path.equals("zombie") || path.equals("husk") || path.equals("drowned") || path.equals("zombie_villager")) {
      return ZOMBIE_SKIN;
    }
    if (path.equals("skeleton") || path.equals("stray") || path.equals("wither_skeleton") || path.equals("bogged")) {
      return BONE;
    }
    if (path.equals("creeper")) {
      return CREEPER_SKIN;
    }
    if (path.equals("spider") || path.equals("cave_spider")) {
      return SPIDER_HIDE;
    }
    return RAW_FLESH;
  }

  private static Vec3 flat(Vec3 v) {
    Vec3 level = new Vec3(v.x(), 0D, v.z());
    return level.lengthSquared() < 1.0E-6D ? Vec3.ZERO : level.normalize();
  }

  private record Bite(UUID target, double bonus, long until, PlayerRef owner) {
  }

  @ConfigDescription("A mob you throw with Grapple turns your pets on it, and their first bites hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of each pet's first bite at levels 1, 2 and 3.", impact = "Higher values make the pack's opening hit harder.")
    double[] biteBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks around you pets must be to join in.", impact = "Higher values call pets from farther.")
    double petRadius = 16D;
    @ConfigDoc(value = "Time the first bite bonus waits, in milliseconds.", impact = "Higher values give pets longer to reach it.")
    long biteMillis = 6000L;
  }
}
