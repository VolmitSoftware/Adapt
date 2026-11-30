package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.BrimstoneFlask;
import art.arcane.adapt.content.mutation.signature.SteamWalker;

/** The abilities of the mutations Nether leads. */
public final class NetherPairs {
  private NetherPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "nether", "brewing", AbilitySlot.FIRST, BrimstoneFlask::new);
    PairAbility.register(registrar, "nether", "seaborne", AbilitySlot.FIRST, SteamWalker::new);
    PairAbility.register(registrar, "nether", "architect", AbilitySlot.FIRST, BrickfiredQuarry::new);
    PairAbility.register(registrar, "nether", "axes", AbilitySlot.SECOND, EmberLumber::new);
    PairAbility.register(registrar, "nether", "brewing", AbilitySlot.THIRD, PiglinApothecary::new);
    PairAbility.register(registrar, "nether", "crafting", AbilitySlot.FIRST, BrickMason::new);
    PairAbility.register(registrar, "nether", "crafting", AbilitySlot.SECOND, DoubleBarter::new);
    PairAbility.register(registrar, "nether", "discovery", AbilitySlot.FIRST, BastionBarter::new);
    PairAbility.register(registrar, "nether", "discovery", AbilitySlot.SECOND, RubbleFinds::new);
    PairAbility.register(registrar, "nether", "enchanting", AbilitySlot.THIRD, BarteredLore::new);
    PairAbility.register(registrar, "nether", "excavation", AbilitySlot.SECOND, AshTreasure::new);
    PairAbility.register(registrar, "nether", "hunter", AbilitySlot.SECOND, LuckyBarter::new);
    PairAbility.register(registrar, "nether", "pickaxe", AbilitySlot.FIRST, ForgeHands::new);
    PairAbility.register(registrar, "nether", "pickaxe", AbilitySlot.THIRD, BrimstoneSkin::new);
    PairAbility.register(registrar, "nether", "stealth", AbilitySlot.SECOND, GildedShadow::new);
    PairAbility.register(registrar, "nether", "seaborne", AbilitySlot.SECOND, ScaldingSkin::new);
    PairAbility.register(registrar, "nether", "agility", AbilitySlot.FIRST, BlazeStride::new);
    PairAbility.register(registrar, "nether", "stealth", AbilitySlot.FIRST, SmolderingVeil::new);
    PairAbility.register(registrar, "nether", "axes", AbilitySlot.FIRST, BurningCleave::new);
    PairAbility.register(registrar, "nether", "swords", AbilitySlot.FIRST, EmberBleed::new);
    PairAbility.register(registrar, "nether", "swords", AbilitySlot.THIRD, HotFlow::new);
    PairAbility.register(registrar, "nether", "golemancy", AbilitySlot.FIRST, Hellforge::new);
    PairAbility.register(registrar, "nether", "taming", AbilitySlot.FIRST, HoundsOfHell::new);
    PairAbility.register(registrar, "nether", "enchanting", AbilitySlot.FIRST, AshLettering::new);
    PairAbility.register(registrar, "nether", "enchanting", AbilitySlot.SECOND, KindledBlade::new);
    PairAbility.register(registrar, "nether", "ranged", AbilitySlot.FIRST, BurningQuiver::new);
    PairAbility.register(registrar, "nether", "tragoul", AbilitySlot.SECOND, BurningSiphon::new);
    PairAbility.register(registrar, "nether", "unarmed", AbilitySlot.FIRST, BankedEmbers::new);
    PairAbility.register(registrar, "nether", "unarmed", AbilitySlot.SECOND, BurningGrip::new);
    PairAbility.register(registrar, "nether", "agility", AbilitySlot.SECOND, SkullLaunch::new);
    PairAbility.register(registrar, "nether", "excavation", AbilitySlot.FIRST, BlastingSkull::new);
    PairAbility.register(registrar, "nether", "hunter", AbilitySlot.FIRST, TrailingSkull::new);
    PairAbility.register(registrar, "nether", "discovery", AbilitySlot.THIRD, SkullSeek::new);
    PairAbility.register(registrar, "nether", "swords", AbilitySlot.SECOND, SkullOpener::new);
    PairAbility.register(registrar, "nether", "pickaxe", AbilitySlot.SECOND, SkullBlast::new);
    PairAbility.register(registrar, "nether", "ranged", AbilitySlot.SECOND, SightedSkull::new);
    PairAbility.register(registrar, "nether", "tragoul", AbilitySlot.FIRST, SkullSiphon::new);
    PairAbility.register(registrar, "nether", "brewing", AbilitySlot.SECOND, SkullFlask::new);
    PairAbility.register(registrar, "nether", "chronos", AbilitySlot.FIRST, WitheringHour::new);
    PairAbility.register(registrar, "nether", "excavation", AbilitySlot.THIRD, CraterSalvage::new);
    PairAbility.register(registrar, "nether", "hunter", AbilitySlot.THIRD, BlastAdrenaline::new);
    PairAbility.register(registrar, "nether", "stealth", AbilitySlot.THIRD, AshCover::new);
    PairAbility.register(registrar, "nether", "axes", AbilitySlot.THIRD, GhastSplitter::new);
    PairAbility.register(registrar, "nether", "taming", AbilitySlot.THIRD, BlastCover::new);
    PairAbility.register(registrar, "nether", "blocking", AbilitySlot.SECOND, GhastShelter::new);
    PairAbility.register(registrar, "nether", "chronos", AbilitySlot.SECOND, CaughtFireball::new);
    PairAbility.register(registrar, "nether", "kinetics", AbilitySlot.SECOND, GhastLaunch::new);
    PairAbility.register(registrar, "nether", "unarmed", AbilitySlot.THIRD, HellfireVolley::new);
    PairAbility.register(registrar, "nether", "ranged", AbilitySlot.THIRD, ShruggedWither::new);
    PairAbility.register(registrar, "nether", "seaborne", AbilitySlot.THIRD, HotSpring::new);
    PairAbility.register(registrar, "nether", "golemancy", AbilitySlot.SECOND, EmberMending::new);
    PairAbility.register(registrar, "nether", "herbalism", AbilitySlot.THIRD, LeechFeast::new);
    PairAbility.register(registrar, "nether", "blocking", AbilitySlot.THIRD, HeatTempered::new);
    PairAbility.register(registrar, "nether", "crafting", AbilitySlot.THIRD, SmeltedWounds::new);
    PairAbility.register(registrar, "nether", "chronos", AbilitySlot.THIRD, SlowBurn::new);
    PairAbility.register(registrar, "nether", "tragoul", AbilitySlot.THIRD, HellfireBurial::new);
    PairAbility.register(registrar, "nether", "golemancy", AbilitySlot.THIRD, WitherRecruit::new);
    PairAbility.register(registrar, "nether", "herbalism", AbilitySlot.FIRST, FungalDiet::new);
    PairAbility.register(registrar, "nether", "agility", AbilitySlot.THIRD, FungusRunner::new);
    PairAbility.register(registrar, "nether", "rift", AbilitySlot.SECOND, WarpedStep::new);
    PairAbility.register(registrar, "nether", "taming", AbilitySlot.SECOND, LavaLeash::new);
    PairAbility.register(registrar, "nether", "blocking", AbilitySlot.FIRST, LavaPlow::new);
    PairAbility.register(registrar, "nether", "kinetics", AbilitySlot.FIRST, LavaSkater::new);
    PairAbility.register(registrar, "nether", "rift", AbilitySlot.FIRST, AshenReturn::new);
    PairAbility.register(registrar, "nether", "herbalism", AbilitySlot.SECOND, FungusRein::new);
    PairAbility.register(registrar, "nether", "architect", AbilitySlot.SECOND, SoulRoad::new);
    PairAbility.register(registrar, "nether", "architect", AbilitySlot.THIRD, StriderPaver::new);
    PairAbility.register(registrar, "nether", "kinetics", AbilitySlot.THIRD, StriderCharge::new);
    PairAbility.register(registrar, "nether", "rift", AbilitySlot.THIRD, StriderGate::new);
  }
}
