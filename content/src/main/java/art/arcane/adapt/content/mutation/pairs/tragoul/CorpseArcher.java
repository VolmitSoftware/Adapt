package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * TragOul leading Ranged, first ability: a kill fires one arrow from your inventory out of the corpse at the nearest
 * mob instead of a bone lance. It is your own shot, so your Ranged adaptations such as Arrow Piercing, Ricochet Bolt
 * and Heartseeker treat it as one.
 */
public final class CorpseArcher extends LanceAbility<CorpseArcher.Config> {
  private static final Id ARROW = Id.minecraft("arrow");

  public CorpseArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected boolean accepts(PlayerRef player, EntityDeathEvent death) {
    return player.gameMode() == GameMode.CREATIVE
        || player.inventory().containsAtLeast(AdaptApi.platform().host().items().create(ARROW), 1);
  }

  @Override
  protected double damage(PlayerRef player, int level, EntityDeathEvent death, double base) {
    return base * byLevel(getConfig().shareByLevel, level);
  }

  @Override
  protected void launch(PlayerRef player, int level, EntityDeathEvent death, Loc from, LivingRef target, double damage) {
    ItemRef arrow = AdaptApi.platform().host().items().create(ARROW);
    if (player.gameMode() != GameMode.CREATIVE && player.inventory().removeSimilar(arrow, 1) != 1) {
      return;
    }
    Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
    double dx = to.x() - from.x();
    double dy = to.y() - from.y();
    double dz = to.z() - from.z();
    double length = Math.max(0.01D, Math.sqrt((dx * dx) + (dy * dy) + (dz * dz)));
    double speed = getConfig().speed;
    Vec3 velocity = new Vec3((dx / length) * speed, (dy / length) * speed, (dz / length) * speed);
    ProjectileRef shot = player.launchProjectile(ARROW, (ProjectileRef projectile) -> {
      projectile.setDamage(damage / speed);
      projectile.setPickupRule(ArrowPickup.DISALLOWED);
    });
    if (shot == null) {
      return;
    }
    // A teleport clears the arrow's speed on arrival.
    shot.teleport(from, TeleportCause.PLUGIN)
        .thenAccept((Boolean moved) -> AdaptApi.scheduler().runEntity(shot, () -> shot.setVelocity(velocity)));
    TragoulCues.play(this, from, TragOulDeclarations.CUE_GHOST_BOW, TragoulCues.toward(from, to).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .burst(Particles.SCULK_SOUL, 6, 0.3D)
            .sound(Sounds.ENTITY_ARROW_SHOOT, 0.8F, 0.8F));
    Fx.attach(this, shot, FxCue.of(TragOulDeclarations.CUE_SOUL_ARROW), FxKind.AESTHETIC, player);
  }

  @ConfigDescription("A kill fires one of your arrows out of the corpse at the nearest mob, carrying your Ranged adaptations.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrow damage as a share of the Corpse Lances damage at levels 1, 2 and 3.", impact = "Higher values make the corpse arrow hit harder.")
    double[] shareByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "Speed of the corpse arrow in blocks per tick; arrow damage grows with speed, so the base damage is divided by it.", impact = "Higher values make the arrow fly flatter and faster.")
    double speed = 2D;

    public Config() {
      cooldownMillisByLevel = chainSpacing();
    }
  }
}
