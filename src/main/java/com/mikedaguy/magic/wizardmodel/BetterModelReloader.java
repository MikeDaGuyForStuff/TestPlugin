package com.mikedaguy.magic.wizardmodel;

import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.BetterModelPlatform;

/**
 * Thin wrapper around BetterModel's reload API, isolated in its own class (like
 * WizardModelManager) so BetterModel's classes are only ever loaded when Magic.java has
 * confirmed the plugin is installed. Used after ArmatureConverter rewrites model files so
 * BetterModel re-imports them without anyone needing to run /bm reload by hand.
 */
public final class BetterModelReloader {

    private BetterModelReloader() {
    }

    /**
     * Triggers a full BetterModel reload (re-imports models, rebuilds its resource pack).
     * Returns true if the reload reported success.
     */
    public static boolean reload() {
        return BetterModel.platform().reload() instanceof BetterModelPlatform.ReloadResult.Success;
    }

    /**
     * Runs the given task at the START of every BetterModel reload - including plain
     * /bm reload - so armature conversion always happens before models are imported and
     * nobody has to remember to use /magicmodels instead.
     */
    public static void onReloadStart(Runnable task) {
        BetterModel.platform().addReloadStartHandler(zipper -> task.run());
    }
}
