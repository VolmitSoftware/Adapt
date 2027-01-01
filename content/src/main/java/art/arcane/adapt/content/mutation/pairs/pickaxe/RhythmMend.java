package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

/** Pickaxes leading Taming, third ability: each Repair Rhythm repair also heals your nearest hurt pet. */
public final class RhythmMend extends PairAbility<RhythmMend.Config> {
  private final RhythmWatch watch = new RhythmWatch(
      (PlayerRef player, int restored) -> fire(player, null, player.location(), false));

  public RhythmMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    requires(PickaxeSignals.REPAIR_RHYTHM);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().healByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand())
        && PickaxeSignals.anyActive(player, PickaxeSignals.REPAIR_RHYTHM, PickaxeSignals.ETERNAL_PICK)) {
      if (PickaxeSignals.dugOre(e)) {
        fire(player, null, player.location(), false, e);
      } else {
        watch.broke(player);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef pet = hurtPet(player, getConfig().radius);
    if (pet == null) {
      return Outcome.MISSED;
    }
    int[] points = context(BlockBreakEvent.class) == null ? getConfig().healByLevel : getConfig().oreHealByLevel;
    pet.setHealth(Math.min(pet.maxHealth(), pet.health() + Math.max(0, byLevel(points, use.level()))));
    Vec3 d = pet.location().position().subtract(player.location().position());
    double height = pet.height();
    BlockStateRef stone = AdaptApi.platform().host().items().blockState(Id.minecraft("stone"));
    cue(player, new FxCue(PickaxesDeclarations.CUE_HEAL_THREAD, FxArgs.builder().entity("target", pet.uuid())
            .number("height", height).number("width", pet.width()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.HEART, 2, d.x(), d.y() + height, d.z(), 0.2D, 0D)
            .particle(Particles.blockCrack(stone), 3, d.x(), d.y() + 0.1D, d.z(), 0.2D, 0.02D)
            .sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.5F, 1.3F));
    return Outcome.INSTANT;
  }

  static @Nullable LivingRef hurtPet(PlayerRef player, double radius) {
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof LivingRef pet) || entity instanceof PlayerRef || !player.uuid().equals(entity.tameOwner())
          || !entity.isValid() || pet.health() >= pet.maxHealth()) {
        continue;
      }
      double distance = entity.location().distanceSquared(player.location());
      if (distance <= bestDistance) {
        best = pet;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("Mining ore heals your closest wounded pet. The smaller repairs from Repair Rhythm keep the pet recovering between veins.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health returned to the nearest wounded pet per hand-mined ore.", impact = "Higher values heal injured companions sooner.")
    int[] oreHealByLevel = {4, 6, 8};
    @ConfigDoc(value = "Health healed per repair at levels 1, 2 and 3.", impact = "Higher values keep pets topped up.")
    int[] healByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks within which a pet is healed.", impact = "Higher values reach pets farther away.")
    double radius = 16D;
  }
}
