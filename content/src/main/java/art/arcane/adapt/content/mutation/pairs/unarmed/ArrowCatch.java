package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** Unarmed leading Ranged, second ability: an empty-handed punch timed at an incoming arrow catches it. */
public final class ArrowCatch extends PairAbility<ArrowCatch.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));

  public ArrowCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().reach, 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() == InteractAction.LEFT_CLICK_AIR && UnarmedKit.emptyHanded(player) && getActiveLevel(player) > 0) {
      ProjectileRef arrow = incoming(player);
      if (arrow != null) {
        fire(player, null, arrow.location(), false, arrow);
      }
    }
  }

  private @Nullable ProjectileRef incoming(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    double reach = getConfig().reach;
    for (EntityRef entity : eye.world().entitiesIn(Box.around(eye.position(), reach, reach, reach),
        (EntityRef candidate) -> candidate instanceof ProjectileRef && ARROWS.contains(candidate.type()))) {
      ProjectileRef arrow = (ProjectileRef) entity;
      Vec3 to = arrow.location().position().subtract(eye.position());
      if (!RangedProjectiles.catchable(arrow) || arrow.isInBlock() || to.lengthSquared() < 1.0E-4D || look.dot(to.normalize()) < getConfig().coneDot
          || arrow.velocity().dot(to) >= 0D) {
        continue;
      }
      return arrow;
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null || !RangedProjectiles.catchable(arrow)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef item = arrow.item() == null || arrow.item().isEmpty()
        ? AdaptApi.platform().host().items().create(arrow.type(), 1) : arrow.item().copyWithAmount(1);
    UnarmedFx.flyIn(item, arrow.location(), player);
    arrow.remove();
    for (ItemRef rest : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), rest);
    }
    cue(player, FxCue.of(UnarmedDeclarations.cue("catch")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.ENTITY_ITEM_PICKUP, 0.8F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An empty-handed punch timed at an incoming arrow catches it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from your eyes an arrow can be caught.", impact = "Higher values catch arrows sooner.")
    double reach = 3D;
    @ConfigDoc(value = "Look dot an arrow must be inside to be caught.", impact = "Lower values catch arrows off to the side.")
    double coneDot = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
