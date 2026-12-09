package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;

/**
 * How a companion's body looks: its skin, its pose, its arm's swing, and what it wears and holds from the pack. It keeps
 * no body of its own: each call is given the body it dresses, so a new body after an unload or a death looks as the last
 * one did.
 */
final class Appearance {
    private final CompanionPack pack;
    private final Posture posture;
    private ResolvableProfile skin = Skins.builtIn(Skins.DEFAULT_BUILT_IN);

    Appearance(Owner owner, Sleep sleep, CompanionPack pack, Consumer<String> say) {
        this.pack = pack;
        this.posture = new Posture(owner, sleep, say);
    }

    /** The skin every new body is made with. */
    ResolvableProfile skin() {
        return skin;
    }

    /** The skin from now on, on this body and every body after it. */
    void skin(ResolvableProfile newSkin, Mannequin body) {
        skin = newSkin;
        body.setProfile(newSkin);
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link Posture}. */
    void pose(Pose pose) {
        posture.ask(pose);
    }

    /** Once a tick, after the companion has decided what to do: the pose follows from it ({@link Posture#update}). */
    void updatePose(Mannequin body, boolean fighting, boolean walking) {
        posture.update(body, fighting, walking);
    }

    /**
     * @platform.paper arm-swing: swingMainHand(). Seen in a client.
     * @platform.neoforge arm-swing: swing(InteractionHand.MAIN_HAND). Tested server side on 26.1.2.
     */
    void swing(Mannequin body) {
        body.swingMainHand();
    }

    /** Puts in the body's hands and on the body what the pack says. */
    void dress(Mannequin body) {
        pack.dress(body);
    }
}
