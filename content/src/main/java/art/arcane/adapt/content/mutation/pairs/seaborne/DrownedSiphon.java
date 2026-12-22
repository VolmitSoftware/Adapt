package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Seaborne leading Enchanting, second ability: a drowned you kill with a trident can give up its trident. */
public final class DrownedSiphon extends PairAbility<DrownedSiphon.Config> {
  private static final Id DROWNED = Id.minecraft("drowned");
  private static final Id WATER = Id.minecraft("water");
  private static final Id ENCHANT_SOUND = Id.minecraft("block.enchantment_table.use");
  private static final ParticleSpec DRIP = ParticleSpec.of(Id.minecraft("dripping_water"));

  public DrownedSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef drowned = e.entity();
    PlayerRef player = e.killer();
    if (player == null || !DROWNED.equals(drowned.type()) || getActiveLevel(player) <= 0 || !byTrident(e, player)
        || !SeaborneKit.TRIDENT.equals(drowned.equipment(EquipmentSlot.MAIN_HAND).type())) {
      return;
    }
    fire(player, drowned, drowned.location(), Mutations.farmed(player, drowned), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    LivingRef drowned = e.entity();
    ItemRef held = drowned.equipment(EquipmentSlot.MAIN_HAND);
    e.drops().removeIf((ItemRef drop) -> SeaborneKit.TRIDENT.equals(drop.type()));
    e.drops().add(held.copyWithAmount(1));
    Loc death = drowned.location();
    Vec3 from = hand(death);
    PlayerRef player = use.player();
    AdaptApi.scheduler().runAt(death, () -> siphon(player, death, from), 1L);
    return Outcome.INSTANT;
  }

  /** The drowned's weapon hand: 1.2 up and 0.35 to its right by its yaw. */
  static Vec3 hand(Loc at) {
    double yaw = Math.toRadians(at.yaw());
    Vec3 right = new Vec3(-Math.cos(yaw), 0D, -Math.sin(yaw));
    return at.position().add(0D, 1.2D, 0D).add(right.multiply(0.35D));
  }

  /** Ink runes leave the dead drowned's hand and settle on the trident it dropped, or where it fell when that is gone. */
  private void siphon(PlayerRef player, Loc death, Vec3 from) {
    ItemEntityRef trident = null;
    double nearest = Double.MAX_VALUE;
    for (EntityRef entity : death.world().nearbyEntities(death.position(), 1.5D, 1.5D, 1.5D)) {
      if (entity instanceof ItemEntityRef item && item.isValid() && SeaborneKit.TRIDENT.equals(item.item().type())) {
        double distance = item.location().position().distanceSquared(death.position());
        if (distance <= 2.25D && distance < nearest) {
          nearest = distance;
          trident = item;
        }
      }
    }
    Loc at = trident == null ? death : trident.location();
    boolean water = WATER.equals(at.world().blockAt(at).type());
    FxCue cue = new FxCue(SeaborneDeclarations.Cues.DROWNED_SIPHON, FxArgs.builder().vector("from", from).flag("water", water)
        .build());
    Consumer<FxEmitter> fallback = (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 8, 0D, 0.6D, 0D, 0.3D, 0.4D)
        .particle(water ? Particles.BUBBLE : DRIP, 3, 0D, 0.2D, 0D, 0.15D, 0.02D)
        .sound(ENCHANT_SOUND, 0.4F, 1.3F);
    if (trident != null) {
      Fx.cue(this, trident, cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, fallback);
    } else {
      Fx.cue(this, death, cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, fallback);
    }
  }

  private static boolean byTrident(EntityDeathEvent e, PlayerRef player) {
    return SeaborneKit.thrower(e.directDamager()) == player
        || (e.directDamager() == player && SeaborneKit.TRIDENT.equals(player.inventory().mainHand().type()));
  }

  @ConfigDescription("A drowned you kill with a trident can drop its own trident, enchantments and all.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the drowned drops its trident at levels 1, 2 and 3.", impact = "Higher values give tridents more often.")
    double[] chanceByLevel = {0.25D, 0.4D, 0.6D};
  }
}
