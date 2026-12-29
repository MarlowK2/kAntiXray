package me.kennydev.antixray;

import java.util.ArrayDeque;

/**
 * Um cubo do mundo em volta do jogador, para responder: cavando um tunel comum AQUI, quantos veios
 * escondidos apareceriam por bloco cavado? Como olha o terreno real, vale para qualquer altura,
 * bioma, dimensao e minerio, inclusive de mods.
 */
final class Terreno {
    static final int RAIO = 20, RAIO_Y = 8;
    /** So contam os tuneis nesta faixa de altura: varios minerios se concentram em poucas camadas. */
    private static final int FAIXA = 5;
    static final int LADO = 2 * RAIO + 1, ALTO = 2 * RAIO_Y + 1;
    /** OUTRO: nao e rocha nem da para ver atraves (bedrock, construcao, fora do mundo). */
    static final short SOLIDO = 0, ABERTO = -1, OUTRO = -2;

    /** Celulas que um tunel revela a cada passo. As 5 primeiras valem para 1 de altura; todas, para 2. */
    private static final int[][] REVELA = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {2, 0}, {1, 1}, {1, -1}};
    private static final int REVELA_1 = 5;

    final int x0, y0, z0;
    /** SOLIDO, ABERTO, OUTRO, ou o numero do minerio + 1. */
    final short[] celulas = new short[LADO * ALTO * LADO];

    Terreno(int cx, int cy, int cz) {
        this.x0 = cx - RAIO;
        this.y0 = cy - RAIO_Y;
        this.z0 = cz - RAIO;
    }

    static int indice(int dx, int dy, int dz) {
        return (dx * LADO + dz) * ALTO + dy;
    }

    boolean dentro(int x, int y, int z) {
        return x >= x0 && y >= y0 && z >= z0 && x < x0 + LADO && y < y0 + ALTO && z < z0 + LADO;
    }

    void por(int x, int y, int z, short valor) {
        if (dentro(x, y, z)) {
            celulas[indice(x - x0, y - y0, z - z0)] = valor;
        }
    }

    /** O que o proprio jogador abriu volta a ser solido, senao os veios ao lado do tunel pareceriam visiveis. */
    void fechar(int x, int y, int z) {
        if (dentro(x, y, z)) {
            int i = indice(x - x0, y - y0, z - z0);
            if (celulas[i] == ABERTO) {
                celulas[i] = SOLIDO;
            }
        }
    }

    /**
     * Veios escondidos revelados por bloco cavado, para cada minerio: [0] pelo bloco que abre uma
     * coluna nova e [1] pelo que so aumenta a altura dela. Tunel de 1 de altura usa so [0]; de 2, um
     * de cada. Consome as celulas; pode rodar fora da thread do servidor.
     */
    double[][] taxas(int minerios) {
        double[][] soma = new double[2][minerios];
        int rocha = 0;
        for (int dx = 0; dx < LADO; dx++) {
            for (int dz = 0; dz < LADO; dz++) {
                for (int dy = RAIO_Y - FAIXA; dy <= RAIO_Y + FAIXA; dy++) {
                    if (celulas[indice(dx, dy, dz)] >= 0) {
                        rocha++;
                    }
                }
            }
        }
        // Projecao do veio vista de lado: quais tuneis possiveis o revelariam.
        int[][] marcas = new int[4][(LADO + 2) * ALTO];
        ArrayDeque<int[]> fila = new ArrayDeque<>();
        int numero = 0;
        for (int dx = 0; dx < LADO; dx++) {
            for (int dz = 0; dz < LADO; dz++) {
                for (int dy = 0; dy < ALTO; dy++) {
                    short tipo = celulas[indice(dx, dy, dz)];
                    if (tipo <= 0) {
                        continue;
                    }
                    numero++;
                    int altura1 = 0, altura2 = 0;
                    boolean exposto = false;
                    celulas[indice(dx, dy, dz)] = SOLIDO;
                    fila.add(new int[] {dx, dy, dz});
                    while (!fila.isEmpty()) {
                        int[] p = fila.poll();
                        exposto = exposto || aberto(p[0] + 1, p[1], p[2]) || aberto(p[0] - 1, p[1], p[2]) || aberto(p[0], p[1] + 1, p[2])
                            || aberto(p[0], p[1] - 1, p[2]) || aberto(p[0], p[1], p[2] + 1) || aberto(p[0], p[1], p[2] - 1);
                        for (int k = 0; k < REVELA.length; k++) {
                            int tunel = p[1] - REVELA[k][0];
                            if (Math.abs(tunel - RAIO_Y) > FAIXA) {
                                continue;
                            }
                            for (int eixo = 0; eixo < 2; eixo++) {
                                int i = tunel * (LADO + 2) + p[eixo * 2] + REVELA[k][1] + 1;
                                if (k < REVELA_1 && marcas[eixo][i] != numero) {
                                    marcas[eixo][i] = numero;
                                    altura1++;
                                }
                                if (marcas[2 + eixo][i] != numero) {
                                    marcas[2 + eixo][i] = numero;
                                    altura2++;
                                }
                            }
                        }
                        int u = Detector.UNIR_VEIO;
                        for (int ax = Math.max(0, p[0] - u); ax <= Math.min(LADO - 1, p[0] + u); ax++) {
                            for (int az = Math.max(0, p[2] - u); az <= Math.min(LADO - 1, p[2] + u); az++) {
                                for (int ay = Math.max(0, p[1] - u); ay <= Math.min(ALTO - 1, p[1] + u); ay++) {
                                    int i = indice(ax, ay, az);
                                    if (celulas[i] == tipo) {
                                        celulas[i] = SOLIDO;
                                        fila.add(new int[] {ax, ay, az});
                                    }
                                }
                            }
                        }
                    }
                    if (!exposto) {
                        soma[0][tipo - 1] += altura1 / 2.0; // media dos dois sentidos de tunel
                        soma[1][tipo - 1] += (altura2 - altura1) / 2.0;
                    }
                }
            }
        }
        double base = Math.max(rocha, LADO * LADO);
        for (int i = 0; i < minerios; i++) {
            // Meio veio a mais: "nao vi nenhum aqui" nunca vira "e impossivel achar um".
            soma[0][i] = (soma[0][i] + 4) / base;
            soma[1][i] = (soma[1][i] + 2) / base;
        }
        return soma;
    }

    private boolean aberto(int dx, int dy, int dz) {
        return dx >= 0 && dy >= 0 && dz >= 0 && dx < LADO && dy < ALTO && dz < LADO && celulas[indice(dx, dy, dz)] == ABERTO;
    }
}
