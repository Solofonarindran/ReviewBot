package fr.reviewbot.infrastructure.out.llm;

import de.kherud.llama.InferenceParameters;
import de.kherud.llama.LlamaModel;
import de.kherud.llama.ModelParameters;


import fr.reviewbot.application.port.out.LanguageModel;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Le modèle local, exécuté dans le processus par llama.cpp (bibliothèque java-llama.cpp).
 *
 * <p>Le modèle n'est chargé qu'à la première question : l'application démarre sans lui. Un seul calcul à la fois
 * (le moteur n'est pas conçu pour des appels simultanés) : les autres workers attendent leur tour.
 * Le format de conversation est celui de Qwen2.5 (ChatML).
 */
public final class LlamaLanguageModel implements LanguageModel, AutoCloseable {

    private static final String END_OF_TURN = "<|im_end|>";

    private final Path location;
    private final int contextSize;
    private final int threads;
    private final int maxTokens;
    private final ReentrantLock lock = new ReentrantLock();
    private Optional<LlamaModel> loaded = Optional.empty();

    /**
     * @param location    fichier .gguf, ou dossier qui en contient un
     * @param contextSize taille de la fenêtre du modèle, en jetons (question et réponse comprises)
     * @param threads     nombre de threads de calcul ; 0 ou moins : la moitié des processeurs
     * @param maxTokens   longueur maximale de la réponse, en jetons
     */
    public LlamaLanguageModel(Path location, int contextSize, int threads, int maxTokens) {
        this.location = Objects.requireNonNull(location, "location");
        if (contextSize < 512 || maxTokens < 1 || maxTokens >= contextSize) {
            throw new IllegalArgumentException("contextSize (au moins 512) doit dépasser maxTokens (au moins 1)");
        }
        this.contextSize = contextSize;
        this.threads = threads > 0 ? threads : Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        this.maxTokens = maxTokens;
    }

    @Override
    public String complete(String system, String user) throws IOException, InterruptedException {
        String prompt = prompt(system, user);
        lock.lockInterruptibly();
        try {
            LlamaModel model = model();
            var inference = new InferenceParameters(prompt)
                    .setTemperature(0.1f)
                    .setNPredict(maxTokens)
                    .setStopStrings(END_OF_TURN);
            return model.complete(inference);

        } finally {
            lock.unlock();
        }
    }

    /** Charge le modèle au premier appel. À appeler en tenant le verrou. */
    private LlamaModel model() throws IOException {
        if (loaded.isPresent()) {
            return loaded.get();
        }
        var file = ModelLocator.locate(location);
        var parameters = new ModelParameters()
                .setModel(file.toString())
                .setCtxSize(contextSize)
                .setThreads(threads)
                .setGpuLayers(0);

            LlamaModel model = new LlamaModel(parameters);
            loaded = Optional.of(model);
            return model;

    }

    /** Le texte envoyé au modèle, au format de conversation de Qwen. */
    static String prompt(String system, String user) {
        return "<|im_start|>system\n" + neutralize(system) + END_OF_TURN + "\n"
                + "<|im_start|>user\n" + neutralize(user) + END_OF_TURN + "\n"
                + "<|im_start|>assistant\n";
    }

    /**
     * Le code relu vient de la PR, donc de quelqu'un qui peut mal faire : on casse toute séquence "&lt;|" pour
     * qu'il ne puisse pas fermer le tour de parole ou en ouvrir un faux.
     */
    static String neutralize(String text) {
        return text.replace("<|", "< |");
    }

    @Override
    public void close() {
        lock.lock();
        try {
            loaded.ifPresent(LlamaModel::close);
            loaded = Optional.empty();
        } finally {
            lock.unlock();
        }
    }
}