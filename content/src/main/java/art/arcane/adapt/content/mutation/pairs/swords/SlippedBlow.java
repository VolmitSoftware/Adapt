package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Agility, third ability: a slide, Air Dash, wall jump or kip-up taken just before a melee blow lands
 * makes it miss, and the next sword hit on that attacker is a critical hit with extra damage.
 */
public final class SlippedBlow extends PairAbility<SlippedBlow.Config> {
  private static final AgilityMoves.MoveKind[] DODGES = {AgilityMoves.MoveKind.SLIDE, AgilityMoves.MoveKind.DASH,
      AgilityMoves.MoveKind.WALL_JUMP, AgilityMoves.MoveKind.KIP};
  private static final Id BREEZE_JUMP = Id.minecraft("entity.breeze.jump");

  private final Map<UUID, Answer> answers = playerState();

  public SlippedBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 2), 1);
    statLore(v, Format.pc(byLevel(getConfig().critBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.entity() instanceof PlayerRef player) {
      dodge(e, player);
    }
    if (!answers.isEmpty() && e.damager() instanceof PlayerRef attacker) {
      answer(e, attacker);
    }
  }

  private void dodge(EntityDamageByEntityEvent e, PlayerRef player) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof LivingRef attacker)
        || e.damager() instanceof ProjectileRef || attacker.uuid().equals(player.uuid())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !SwordsKit.isSword(player.inventory().mainHand())
        || !AgilityMoves.movedWithin(player, byLevel(getConfig().windowMillisByLevel, level), DODGES)) {
      return;
    }
    fire(player, attacker, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setCancelled(true);
    answers.put(player.uuid(), new Answer(attacker.uuid(), System.currentTimeMillis() + getConfig().critWindowMillis,
        byLevel(getConfig().critBonusByLevel, use.level())));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Vec3 away = player.location().position().subtract(attacker.location().position()).withY(0D);
    dodgeFx(player, away.lengthSquared() > 1.0E-6D ? away.normalize() : player.location().direction().withY(0D));
    return Outcome.QUIET;
  }

  /** The critical answer: the next sword hit on the attacker the blow missed, within the window. */
  private void answer(EntityDamageByEntityEvent e, PlayerRef player) {
    Answer answer = answers.get(player.uuid());
    if (answer == null) {
      return;
    }
    if (answer.until() < System.currentTimeMillis()) {
      answers.remove(player.uuid());
      return;
    }
    if (!(e.entity() instanceof LivingRef target) || !answer.attacker().equals(target.uuid())
        || resolveMeleeContext(e, ItemKinds::isSword) == null) {
      return;
    }
    answers.remove(player.uuid());
    e.setDamage(e.damage() * (1D + answer.bonus()));
    CritMarks.mark(e);
    critFx(player, target);
  }

  private void dodgeFx(PlayerRef player, Vec3 away) {
    Loc stood = player.location();
    cue(stood, new FxCue(SwordsDeclarations.CUE_SLIPPED_BLOW, FxArgs.builder().vector("direction", away).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 1F), 8, 0D, 0.9D, 0D, 0.3D, 0D)
            .chord(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.6F, 1.1F, BREEZE_JUMP, 0.4F, 0.7F));
    SwordsPack.card(this, stood.add(0D, 0.9D, 0D), player, PackLook.VEIL_SMALL, SkillMaterial.AGILITY_AIR, 1D, 6);
  }

  private void critFx(PlayerRef player, LivingRef target) {
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 direction = target.location().position().subtract(player.location().position()).withY(0D);
    cue(contact, new FxCue(SwordsDeclarations.CUE_SLIPPED_BLOW, FxArgs.builder()
            .vector("direction", direction.lengthSquared() > 1.0E-6D ? direction.normalize() : Vec3.ZERO)
            .flag("crit", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.15D, 0.25D)
            .particle(Particles.dust(SkillMaterial.SWORDS_GOLD, 0.6F), 2, 0D, 0D, 0D, 0.05D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.9F, 1F));
    SwordsPack.card(this, contact, player, PackLook.STAR, SkillMaterial.SWORDS_GOLD, 0.3D, 4);
  }

  /** A dodged blow waiting for its critical answer. */
  private record Answer(UUID attacker, long until, double bonus) {
  }

  @ConfigDescription("A move just before a melee blow lands makes it miss; your next sword hit on that attacker is a critical.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds before the blow lands a move still dodges it, at levels 1, 2 and 3.", impact = "Higher values make the dodge easier to time.")
    long[] windowMillisByLevel = {350L, 400L, 450L};
    @ConfigDoc(value = "Extra damage of the critical answer at levels 1, 2 and 3, as a share of the hit.", impact = "Higher values punish the attacker harder.")
    double[] critBonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Milliseconds after the dodge the critical answer waits for your sword hit.", impact = "Higher values give more time to answer.")
    long critWindowMillis = 2_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
