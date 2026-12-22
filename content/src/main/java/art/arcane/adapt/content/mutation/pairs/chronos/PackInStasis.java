package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.UUID;

/**
 * Chronos leading Taming, second ability: your pets bite mobs pinned in your field harder. The field already leaves
 * the caster's own pets free to move.
 */
public final class PackInStasis extends PairAbility<PackInStasis.Config> {
  static final Id BITE = Id.adapt("chronos/pack_in_stasis");
  static final Id FREE = Id.adapt("chronos/pack_in_stasis_free");
  private static final Id SAND = Id.minecraft("sand");
  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);

  public PackInStasis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().biteDamageByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!fields.any() || e.damager() instanceof PlayerRef || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    UUID ownerId = e.damager().tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0 || fields.pinning(ownerId, target) == null) {
      return;
    }
    fire(owner, target, target.location(), false, e);
  }

  /** Marks the owner's pets standing in a field as it opens, so their free movement leaves prints. */
  private void opened(StasisKit.Field field) {
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    Loc center = field.center();
    double radius = field.radius();
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && owner.uuid().equals(candidate.tameOwner()))) {
      if (entity.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      FxAttach prints = Fx.attach(this, entity, FxCue.of(FREE), FxKind.AESTHETIC, owner);
      field.onEnd(prints::end);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().biteDamageByLevel, use.level()));
    EntityRef pet = e.damager();
    EntityRef target = e.entity();
    Vec3 bite = biteDirection(pet, target);
    Loc mark = bitePoint(target, bite);
    cue(mark, new FxCue(BITE, FxArgs.builder().number("radius", 0.3D).id("pet", pet.type()).vector("direction", bite).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> cueFx
        .particle(ChronosCues.crack(SAND), 4, 0D, 0D, 0D, 0.1D, 0.02D)
        .particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.1D, 0.05D)
        .sound(Sounds.BLOCK_SAND_BREAK, 0.4F, 1.3F)
        .sound(speciesBite(pet.type()), 0.4F, 1.0F));
    return Outcome.INSTANT;
  }

  /** The level unit vector from the biting pet toward its target; south when they overlap. */
  static Vec3 biteDirection(EntityRef pet, EntityRef target) {
    Vec3 flat = target.location().position().subtract(pet.location().position()).withY(0D);
    return flat.lengthSquared() > 1.0E-6D ? flat.normalize() : new Vec3(0D, 0D, 1D);
  }

  /** Where the jaws met: low on the target's flank facing the pet. */
  static Loc bitePoint(EntityRef target, Vec3 bite) {
    return target.location().add(bite.multiply(-target.width() * 0.5D)).add(0D, Math.min(target.height() * 0.4D, 0.9D), 0D);
  }

  /** The pet's own bite noise: a growl for a wolf, a hiss for a cat, a fox's bite otherwise. */
  static Id speciesBite(Id pet) {
    String path = pet == null ? "" : pet.path();
    if (path.equals("wolf")) {
      return Sounds.ENTITY_WOLF_GROWL;
    }
    return path.equals("cat") ? Id.minecraft("entity.cat.hiss") : Id.minecraft("entity.fox.bite");
  }

  @ConfigDescription("Your pets bite mobs pinned in your stasis field harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to a pet's bite on a pinned mob at levels 1, 2 and 3.", impact = "Higher values make the pack hit harder.")
    double[] biteDamageByLevel = {3D, 5D, 7D};
  }
}
