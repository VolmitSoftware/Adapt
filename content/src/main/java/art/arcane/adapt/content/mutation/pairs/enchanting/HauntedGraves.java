package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Excavation, first ability: a mob a grave raises against you wears one enchanted piece, and
 * killing it pays more experience and may siphon that enchantment into a book.
 */
public final class HauntedGraves extends PairAbility<HauntedGraves.Config> {
  private static final DataKey<String> HAUNT = DataKey.adapt("enchanting-haunted-grave", DataCodecs.STRING);
  private static final List<Piece> PIECES = List.of(
      new Piece(EquipmentSlot.HEAD, Id.minecraft("iron_helmet"), Id.minecraft("protection")),
      new Piece(EquipmentSlot.CHEST, Id.minecraft("iron_chestplate"), Id.minecraft("thorns")),
      new Piece(EquipmentSlot.FEET, Id.minecraft("iron_boots"), Id.minecraft("feather_falling")),
      new Piece(EquipmentSlot.MAIN_HAND, Id.minecraft("iron_sword"), Id.minecraft("sharpness")),
      new Piece(EquipmentSlot.MAIN_HAND, Id.minecraft("iron_shovel"), Id.minecraft("efficiency")),
      new Piece(EquipmentSlot.LEGS, Id.minecraft("iron_leggings"), Id.minecraft("unbreaking")));

  public HauntedGraves(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().payoutByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().bookChanceByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CreatureSpawnEvent e) {
    LivingRef mob = e.entity();
    if (!CombatXp.isGraveMob(mob) || !(mob instanceof MobRef raised) || !(raised.target() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || !e.entity().data().has(HAUNT) || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death != null) {
      return siphon(use, death);
    }
    CreatureSpawnEvent spawn = context(CreatureSpawnEvent.class);
    if (spawn == null) {
      return Outcome.MISSED;
    }
    LivingRef mob = spawn.entity();
    Piece piece = PIECES.get(ThreadLocalRandom.current().nextInt(PIECES.size()));
    ItemRef gear = AdaptApi.platform().host().items().create(piece.item());
    if (gear.isEmpty()) {
      return Outcome.MISSED;
    }
    int level = 1 + ThreadLocalRandom.current().nextInt(Math.max(1, getConfig().maxPieceLevel));
    gear.setEnchantment(piece.enchantment(), level);
    mob.setEquipment(piece.slot(), gear);
    mob.setEquipmentDropChance(piece.slot(), 0F);
    mob.data().set(HAUNT, piece.enchantment() + "=" + level);
    fx(mob.location().add(0, 1D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
        .particle(Particles.ENCHANT, 12, 0, 0.5D, 0, 0.4D, 0.05D);
    return Outcome.INSTANT;
  }

  private Outcome siphon(BlockUse use, EntityDeathEvent death) {
    String haunt = death.entity().data().get(HAUNT);
    if (haunt == null) {
      return Outcome.MISSED;
    }
    death.entity().data().remove(HAUNT);
    death.setDroppedExp((int) Math.round(Math.max(0, death.droppedExp()) * byLevel(getConfig().payoutByLevel, use.level())
        + getConfig().bonusExperience));
    String[] parts = haunt.split("=", 2);
    if (parts.length == 2 && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().bookChanceByLevel, use.level())) {
      ItemRef book = EnchantingGrindstones.book(Id.parse(parts[0]), Integer.parseInt(parts[1]));
      if (book != null) {
        death.drops().add(book);
      }
    }
    fx(death.entity().location().add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .helix(Particles.ENCHANT, 0.6D, 1.4D, 4, 0);
    return Outcome.INSTANT;
  }

  private record Piece(EquipmentSlot slot, Id item, Id enchantment) {
  }

  @ConfigDescription("Grave mobs raised against you wear one enchanted piece and pay more when you kill them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience a haunted grave mob drops, as a multiple of its own, at levels 1, 2 and 3.", impact = "Higher values pay more experience.")
    double[] payoutByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Flat experience added to a haunted grave mob's drop.", impact = "Higher values pay more experience.")
    int bonusExperience = 5;
    @ConfigDoc(value = "Chance a haunted grave mob gives up its enchantment as a book, at levels 1, 2 and 3.", impact = "Higher values drop books more often.")
    double[] bookChanceByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Highest level of the enchantment on a grave mob's piece.", impact = "Higher values put stronger enchantments on grave mobs.")
    int maxPieceLevel = 2;
  }
}
