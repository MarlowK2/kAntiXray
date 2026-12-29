# kAntiXray

Descubra se seus jogadores estão usando Xray. Feito por **KennyDev**. Créditos: zLuccaa_ e Duaaal.

O plugin original é de 2015. Esta é a versão mod, reescrita do zero.

- **Um único .jar** para Fabric, Forge e NeoForge
- **Minecraft 26.1 a 26.4.1** (Java 25)
- Só precisa estar **no servidor**; não depende do Fabric API nem de outro mod
- Vigia **todos os minérios**, inclusive os de outros mods (blocos com nome terminado em `_ore`)

> **Ainda não foi testado em um servidor de verdade.** Teste em um servidor de testes antes de usar. Não funciona em Paper/Spigot: é um mod, não um plugin.

## Instalar

1. Baixe o `kAntiXray.jar` na página de [Releases](../../releases).
2. Coloque na pasta `mods` do servidor.
3. Reinicie. A config aparece em `config/kantixray/config.txt`.

## Comandos (OP nível 2)

| Comando | O que faz |
|---|---|
| `/kxray` | Lista quem encontrou minério escondido, os mais suspeitos primeiro |
| `/kxray ver <jogador>` | Detalhes por minério e os últimos lugares |
| `/kxray recarregar` | Relê a config (o histórico dos jogadores recomeça) |

## Como ele decide

Quem usa xray cava direto até minérios que não dava para ver. O mod:

1. Conta por **grupo de minério** (blocos do mesmo minério grudados), não por bloco. Achar 8 diamantes juntos é um achado só.
2. Só considera os **escondidos**. Minério que aparecia em caverna, água ou lava não conta.
3. Lê o terreno em volta e calcula quantos grupos um túnel comum acharia **naquele lugar**.
4. Avisa quando a pessoa achou muito mais do que isso, por um trecho longo demais para ser sorte.

O aviso fica assim:

```
Fulano [Muito suspeito] de Xray. ferro: 14 grupos escondidos em 210 blocos, 4,5x o normal deste terreno.
```

São ignorados: modo criativo, área protegida, bloco recolocado e jogador falso de mod.

## Limites

Resultados de **simulação**, na sensibilidade normal:

- Nenhum alarme falso em 3.600 jogadores honestos simulados.
- Xray direto: detectado em 100% dos casos, menos carvão (66%).
- Quem dobra o caminho para disfarçar: 88% ou mais em diamante, netherita, ouro, esmeralda, lápis e redstone; 54% em ferro; cobre, quartzo e carvão quase sempre escapam.
- Quem disfarça muito quase sempre escapa.

Use o aviso para ir observar o jogador, não como prova. Por isso o mod **não bane sozinho**; dá para configurar um comando em `comando =`.

## Config

| Opção | Padrão | Para que serve |
|---|---|---|
| `avisar-staff` | `true` | Avisa os OPs no chat. Console e log sempre recebem |
| `staff-extra` | vazio | Outros nomes que recebem o aviso sem ter OP |
| `log` | `true` | Um arquivo por jogador em `config/kantixray/logs` |
| `comando` | vazio | Comando do console no nível "Muito suspeito" (`%player%` = nome) |
| `sensibilidade` | `normal` | `baixa`, `normal` ou `alta` |
| `ignorar` | vazio | Blocos que não devem ser vigiados |
| `minerio.NOME` | vazio | Outros blocos para vigiar |

## Compilar

Precisa de Java 25 e Gradle 9.9:

```
gradle build
```

O GitHub compila contra a 26.1.2, 26.2, 26.3 e 26.4.1 e confere se o resultado é idêntico em todas.
