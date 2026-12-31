package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Discovery, second ability: an unseen hit on a mob can lift a relic, a head, a pottery sherd or a trim
 * template, which Relic Appraiser pays Discovery XP for when you look it over. Each mob can be pilfered once.
 */
public final class RelicPilfer extends PairAbility<RelicPilfer.Config> {
  private static final DataKey<Byte> PILFERED = DataKey.adapt("stealth_relic_pilfered", DataCodecs.BYTE);
  private static final List<Id> RELICS = List.of(
      Id.minecraft("archer_pottery_sherd"), Id.minecraft("prize_pottery_sherd"), Id.minecraft("skull_pottery_sherd"),
      Id.minecraft("danger_pottery_sherd"), Id.minecraft("heart_pottery_sherd"), Id.minecraft("howl_pottery_sherd"),
      Id.minecraft("sentry_armor_trim_smithing_template"), Id.minecraft("wild_armor_trim_smithing_template"),
      Id.minecraft("coast_armor_trim_smithing_template"), Id.minecraft("zombie_head"), Id.minecraft("skeleton_skull"),
      Id.minecraft("creeper_head"));

  private static final Rgb PILFERED_MARK = new Rgb(214, 176, 82);
  private static final int MARK_TICKS = 60;

  public RelicPilfer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("decorated_pot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob) || mob.data().has(PILFERED)
        || !StealthExecution.isExecutable(combat.attacker(), mob) || !StealthKit.unseenBy(combat.attacker(), mob)) {
      return;
    }
    fire(combat.attacker(), mob, mob.location(), Mutations.farmed(combat.attacker(), mob));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = use.target();
    PlayerRef player = use.player();
    if (mob == null || mob.data().has(PILFERED)) {
      return Outcome.MISSED;
    }
    mob.data().set(PILFERED, (byte) 1);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef relic = AdaptApi.platform().host().items().create(RELICS.get(random.nextInt(RELICS.size())));
    Loc belt = mob.location().add(0, 1, 0);
    UnarmedFx.outline(getId().toString(), player, mob, PILFERED_MARK, MARK_TICKS);
    for (ItemRef left : player.inventory().addItem(relic)) {
      player.world().dropItem(mob.location().position(), left);
    }
    cue(belt, FxCue.of(StealthDeclarations.cue("relic_pilfer")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.only(player).sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.22F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An unseen hit can lift a relic from the mob for Relic Appraiser.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an unseen hit lifts a relic at levels 1, 2 and 3.", impact = "Higher values find relics more often.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.4D};
  }
}
