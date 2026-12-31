package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Agility leading Crafting, third ability: the durability a Masterwork roll put on armor you made becomes a Reserve.
 * While you sprint, slide or have just dashed or wall jumped, a share of each hit that lands is paid from the Reserve of
 * your worn pieces instead of your health. Mending, anvils and every other repair leave the Reserve alone; only a Grand
 * Artisan reforge or a new craft fills it.
 */
public final class SparePlates extends PairAbility<SparePlates.Config> {
  private static final Id CUE_PLATES = Id.adapt("agility/spare_plates");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD,
      EquipmentSlot.FEET);

  public SparePlates(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().playerShareByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().reservePerDamage, 0), 3);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 4);
  }

  /** After Untouchable's sidestep, which cancels a shot before it lands. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0
        || !moving(player) || reserve(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  private boolean moving(PlayerRef player) {
    if (player.isSprinting() || AgilityMoves.movedWithin(player, getConfig().windowMillis,
        AgilityMoves.MoveKind.DASH, AgilityMoves.MoveKind.WALL_JUMP)) {
      return true;
    }
    Slipstream stream = AgilityMoves.slipstream();
    return stream != null && stream.sliding(player);
  }

  private static boolean own(PlayerRef player, ItemRef piece) {
    return player.uuid().equals(CraftingMasterwork.maker(piece));
  }

  /** Reserve left across the worn pieces this player made. */
  int reserve(PlayerRef player) {
    int total = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = player.inventory().armor(slot);
      if (own(player, piece)) {
        total += CraftingMasterwork.reserve(piece);
      }
    }
    return total;
  }

  /** Spends up to {@code points} Reserve from the worn pieces in order; the first piece touched is returned in {@code hit}. */
  private int spend(PlayerRef player, int points, ItemRef[] hit) {
    int left = points;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = player.inventory().armor(slot);
      if (left <= 0) {
        break;
      }
      int take = own(player, piece) ? Math.min(left, CraftingMasterwork.reserve(piece)) : 0;
      if (take > 0 && CraftingMasterwork.spendReserve(piece, take)) {
        player.inventory().setArmor(slot, piece);
        left -= take;
        if (hit[0] == null) {
          hit[0] = piece;
        }
      }
    }
    return points - left;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double[] shares = hit.causingEntity() instanceof PlayerRef ? getConfig().playerShareByLevel : getConfig().shareByLevel;
    double diverted = hit.damage() * byLevel(shares, use.level());
    ItemRef[] touched = {null};
    int spent = spend(player, (int) Math.ceil(diverted * getConfig().reservePerDamage - 1.0E-6D), touched);
    if (spent <= 0) {
      return Outcome.MISSED;
    }
    hit.setDamage(hit.damage() - (spent / (double) getConfig().reservePerDamage));
    Id item = touched[0].type();
    cue(player, new FxCue(CUE_PLATES, FxArgs.builder().id("item", item).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> {
          fx.burst(Particles.CRIT, 4, 0.3D);
          fx.sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.6F, 1.1F);
        });
    return Outcome.QUIET;
  }

  @ConfigDescription("While you move fast, a share of each hit is paid from the Reserve on the Masterwork armor you made instead of your health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a hit paid from the Reserve at levels 1, 2 and 3.", impact = "Higher values spare more health per hit.")
    double[] shareByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Share of a hit from a player paid from the Reserve at levels 1, 2 and 3.", impact = "Higher values blunt player hits more.")
    double[] playerShareByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Reserve points one point of damage costs.", impact = "Higher values drain the Reserve faster.")
    int reservePerDamage = 10;
    @ConfigDoc(value = "Milliseconds after an air dash or wall jump that still count as moving.", impact = "Higher values keep the Reserve on longer after a move.")
    long windowMillis = 2_000L;
  }
}
