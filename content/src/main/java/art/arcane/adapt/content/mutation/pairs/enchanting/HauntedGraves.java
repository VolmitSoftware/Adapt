package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.adaptation.excavation.ExcavationGraveDigger;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.excavation.Graves;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Excavation, first ability: a mob a grave raises against you wears one enchanted piece, and
 * killing it pays more experience and may siphon that enchantment into a book. Inside the mutation Grave Digger is
 * fused into Gravekeeper, which opens no graves, so earthen shovel digs open the ability's own.
 */
public final class HauntedGraves extends PairAbility<HauntedGraves.Config> {
  private static final Rgb SIPHON = new Rgb(170, 110, 240);
  private static final DataKey<String> HAUNT = DataKey.adapt("enchanting-haunted-grave", DataCodecs.STRING);
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();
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

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      ExcavationGraveDigger.raiseGrave(player, e.block().location());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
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
    EnchantingCues.play(this, mob.location().add(0, 1D, 0), EnchantingDeclarations.CUE_GEAR_GLYPHS,
        FxArgs.builder().color("tint", EnchantingPairKit.runeColor(piece.enchantment())).integer("count", 6).build(),
        FxPriority.TRANSITION, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0, 0.5D, 0, 0.4D, 0.05D));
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
    Loc corpse = death.entity().location().add(0, 1D, 0);
    Loc to = use.player().location().add(0, 1.2D, 0);
    EnchantingCues.play(this, corpse, EnchantingDeclarations.CUE_SIPHON, FxArgs.builder().integer("glyphs", 6)
            .integer("book", death.drops().isEmpty() ? 0 : 8).number("x", to.x() - corpse.x()).number("y", to.y() - corpse.y())
            .number("z", to.z() - corpse.z()).build(), FxPriority.COMBAT, use.player(),
        (FxEmitter fx) -> {
          TradeLooks.glyphsRig(this, death.entity().location(), 0.75D, 0.3D, 1.2D, true, 10, SIPHON, FxKind.AESTHETIC,
              use.player());
          Looks.tetherRig(this, corpse, to, 10, SIPHON, FxKind.AESTHETIC, use.player());
        });
    return Outcome.INSTANT;
  }

  private record Piece(EquipmentSlot slot, Id item, Id enchantment) {
  }

  @ConfigDescription("Earthen digs open graves whose mobs wear one enchanted piece and pay more when you kill them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more haunted graves.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Experience a haunted grave mob drops, as a multiple of its own, at levels 1, 2 and 3.", impact = "Higher values pay more experience.")
    double[] payoutByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Flat experience added to a haunted grave mob's drop.", impact = "Higher values pay more experience.")
    int bonusExperience = 5;
    @ConfigDoc(value = "Chance a haunted grave mob gives up its enchantment as a book, at levels 1, 2 and 3.", impact = "Higher values drop books more often.")
    double[] bookChanceByLevel = {0.45D, 0.65D, 0.9D};
    @ConfigDoc(value = "Highest level of the enchantment on a grave mob's piece.", impact = "Higher values put stronger enchantments on grave mobs.")
    int maxPieceLevel = 2;
  }
}
