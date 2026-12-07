# Algoritmo do Valentão (Bully) — Java 17+, TCP

Cada processo (com ID único) é uma instância independente do programa, e a comunicação é feita por **sockets TCP**. O projeto pode ser executado de dois modos:

- **Rede real (entrega/demonstração):** um processo em cada computador, na mesma rede local.
- **Teste local:** todos os processos no mesmo computador, em terminais diferentes e portas diferentes. Serve só para testar antes da demonstração.

Os scripts da pasta `scripts/` são **opcionais**. Tudo pode ser feito com os comandos manuais descritos abaixo.

## 1. Estrutura

```
src/bully/
  Main.java                    ponto de entrada
  config/   Config, PeerInfo            processo e configuração
  net/      TcpServer, TcpClient        comunicação TCP (threads)
  message/  Message, MessageType, MessageHandler   tratamento de mensagens
  core/     BullyNode, EventLog, NodeState, PeerStatus   lógica do Bully e log
  ui/       TerminalUI                  interface de terminal
config/     maquina1..4.properties      configurações para 4 computadores reais
            local1..4.properties        configurações para teste local
scripts/    compile / run (.sh e .bat)  atalhos opcionais
```

**Protocolo:** uma linha de texto por mensagem: `TIPO;remetente;destinatário;timestamp`.
Tipos exigidos: `ELECTION`, `OK`, `COORDINATOR`. Tipos **auxiliares** usados só na detecção de falhas: `PING`/`PONG` (ocultos do histórico por padrão; `log.ping=true` os mostra). `OK` e `PONG` voltam na mesma conexão TCP da requisição.

**Algoritmo implementado:** quem suspeita do coordenador envia `ELECTION` (em paralelo) aos IDs maiores; quem recebe responde `OK` e inicia a própria eleição; se ninguém superior responde dentro do timeout, o processo se declara coordenador e envia `COORDINATOR` a todos; se algum respondeu `OK`, aguarda `COORDINATOR` (`coordinator.timeout.ms`) e, se não chegar, reinicia a eleição. Todo processo que **inicia ou volta à rede** dispara uma eleição, então o de maior ID ativo assume.

**Detecção de falhas:** um monitor envia `PING` a todos a cada `monitor.interval.ms`. Falha de conexão ou falta de resposta no timeout incrementa um contador; após `failure.threshold` falhas consecutivas o processo é marcado como **SUSPEITO** (nunca "caído"), pois pode ser falha de rede ou lentidão. Ao voltar a responder, volta a **ATIVO**. Cada mensagem usa uma conexão nova, então desconexões e reconexões não derrubam o programa.

## 2. Requisitos

**JDK 17 ou superior** (precisa do compilador `javac`, não basta o JRE). Confira:

```
javac -version
java -version
```

Se `javac` não for reconhecido, instale um JDK e abra um terminal novo.

## 3. Compilar (manual, sem scripts)

Todos os comandos devem ser executados **na pasta do projeto**, a que contém `src` e `config` lado a lado. Se ao extrair o zip as pastas ficarem aninhadas (`bully-java\bully\src`), entre na pasta que realmente contém `src`.

O comando abaixo funciona igual no **Windows (CMD e PowerShell), Linux e macOS**:

```
javac -d out -sourcepath src src/bully/Main.java
```

(No Windows também aceita `src\bully\Main.java`.) O `-sourcepath src` faz o `javac` encontrar sozinho as demais classes, e a pasta `out` é criada automaticamente.

Para garantir compatibilidade com Java 17, pode-se acrescentar `--release 17`:

```
javac --release 17 -d out -sourcepath src src/bully/Main.java
```

Alternativas que compilam todos os arquivos explicitamente:

```
# Linux / macOS
javac --release 17 -d out $(find src -name "*.java")

# Windows CMD
dir /s /b src\*.java > sources.txt
javac --release 17 -d out @sources.txt

# Windows PowerShell
javac --release 17 -d out (Get-ChildItem -Recurse -Filter *.java src).FullName
```

Conferir se compilou:

```
dir out\bully          (Windows)
ls out/bully           (Linux / macOS)
```

Devem aparecer `Main.class` e as pastas `config`, `core`, `message`, `net` e `ui`.

Só é preciso recompilar se o código-fonte (`.java`) mudar. Alterar um arquivo `.properties` não exige recompilar, basta reiniciar o processo.

## 4. Executar (manual, sem scripts)

Cada processo é iniciado com o arquivo de configuração dele, na pasta do projeto:

```
java -cp out bully.Main config/maquina1.properties
```

No Windows pode-se usar `\` nos caminhos (`config\maquina1.properties`). Se esquecer o arquivo, o programa exibe a mensagem de uso e encerra.

**Importante:** execute sempre da pasta do projeto, onde existem `out` e `config`. Se aparecer `ClassNotFoundException`, você está em outra pasta ou ainda não compilou. Se aparecer `NoSuchFileException`, o arquivo `.properties` informado não existe naquele caminho.

## 5. Modo A — Teste local (um computador, vários terminais)

Todos os processos usam o mesmo endereço (`localhost`), então **cada um precisa de uma porta diferente**: uma porta só pode ser aberta por um programa por vez no mesmo endereço. Os arquivos `config/local1.properties` a `local4.properties` já fazem isso (portas 6001 a 6004) e usam tempos menores, para o teste ser rápido.

1. Compile (seção 3).
2. Abra **4 terminais**, todos na pasta do projeto.
3. Rode um processo em cada terminal:

```
java -cp out bully.Main config/local1.properties
java -cp out bully.Main config/local2.properties
java -cp out bully.Main config/local3.properties
java -cp out bully.Main config/local4.properties
```

4. Após alguns segundos, digite `1` em qualquer terminal: o coordenador deve ser o **processo 4**.
5. Para simular a queda do coordenador, aperte `Ctrl+C` no terminal do 4 (ou feche a janela). Veja nos outros a eleição e o processo 3 virar coordenador.
6. Rode de novo o comando do `local4`: ele retorna, vence a eleição e volta a ser coordenador.

Não é preciso configurar IP nem firewall nesse modo.

**Se quiser reaproveitar os `maquina1..4.properties` no teste local:** troque as quatro linhas `peer.N` (iguais nos 4 arquivos) por `peer.1=localhost:6001`, `peer.2=localhost:6002`, `peer.3=localhost:6003` e `peer.4=localhost:6004`, sem alterar a linha `id`. Guarde uma cópia dos originais para a demonstração em rede.

> O teste local não substitui a demonstração: o requisito do trabalho é rodar em computadores diferentes (Modo B).

## 6. Modo B — Rede real (um processo por computador)

### 6.1 Descobrir e configurar os IPs

| Sistema | Comando |
|---|---|
| Windows | `ipconfig` → "Endereço IPv4" do adaptador em uso |
| Linux | `ip -4 addr` ou `hostname -I` |
| macOS | `ipconfig getifaddr en0` (Wi-Fi) / `en1` |

Todas as máquinas devem estar na **mesma rede/sub-rede** (ex.: `192.168.0.x`). Anote o IP de cada uma e edite o bloco `peer.N=IP:PORTA` — **idêntico nas 4 máquinas**. Prefira IPs fixos (reserva no roteador ou IP estático), senão o IP pode mudar entre testes. Confirme a conectividade: `ping 192.168.0.12`.

Exemplo com quatro computadores:

| Máquina | ID | IP | Arquivo |
|---|---|---|---|
| A | 1 | 192.168.0.11 | config/maquina1.properties |
| B | 2 | 192.168.0.12 | config/maquina2.properties |
| C | 3 | 192.168.0.13 | config/maquina3.properties |
| D | 4 | 192.168.0.14 | config/maquina4.properties |

Todas usam a porta TCP **5000** (pode mudar em cada `peer.N`, desde que o servidor daquele processo escute nela). Pode haver mais de 4 máquinas: basta incluir os `peer.N` adicionais em **todos** os arquivos e criar um arquivo com um novo `id` para cada máquina.

### 6.2 Firewall (liberar TCP 5000 de entrada, em cada máquina)

**Windows (PowerShell como administrador):**
```powershell
netsh advfirewall firewall add rule name="Bully TCP 5000" dir=in action=allow protocol=TCP localport=5000
```
Se a rede estiver como "Pública", mude para "Privada" (ou a regra pode não valer para ela).

**Linux (ufw):** `sudo ufw allow 5000/tcp`  
**Linux (firewalld):** `sudo firewall-cmd --add-port=5000/tcp --permanent && sudo firewall-cmd --reload`  
**macOS:** Ajustes do Sistema → Rede → Firewall → permitir conexões de entrada para o `java` (ou desative o firewall durante o teste).

Testar a porta a partir de outra máquina (com o processo rodando): `nc -zv 192.168.0.12 5000` (Linux/macOS) ou `Test-NetConnection 192.168.0.12 -Port 5000` (PowerShell).

Erro "Connection refused/timed out" = processo não iniciado, IP errado ou firewall.

### 6.3 Compilar e executar

Copie a pasta do projeto para cada computador (ou compile em um e copie `out/` junto com `config/`). Em cada máquina, compile (seção 3) e rode **o arquivo dela**:

```
java -cp out bully.Main config/maquina1.properties    # máquina A
java -cp out bully.Main config/maquina2.properties    # máquina B
java -cp out bully.Main config/maquina3.properties    # máquina C
java -cp out bully.Main config/maquina4.properties    # máquina D
```

## 7. Interface de terminal

```
[1] Estado do sistema  [2] Participantes  [3] Historico de mensagens
[4] Iniciar eleicao    [5] Alternar log ao vivo  [0] Sair
```

O estado mostra ID/endereço local, coordenador atual e a lista de participantes com estado (ATIVO / SUSPEITO / DESCONHECIDO). O histórico (e o arquivo `logs/processo-N.log`) traz horário, direção, tipo, remetente e destinatário.

## 8. Testes

Valem para os dois modos. No modo local, troque "máquina" por "terminal" e use os arquivos `local`.

**Teste 1 — Eleição inicial.** Inicie os 4 processos (qualquer ordem). *Esperado:* em poucos segundos todos mostram coordenador = 4 (opção 1).

**Teste 2 — Falha do coordenador e nova eleição.** No processo 4, encerre com `Ctrl+C` (em rede real, também é possível desligar o cabo/Wi-Fi). *Esperado:* em ~`monitor.interval × failure.threshold` os processos 1–3 marcam o 4 como SUSPEITO e iniciam eleição; no processo 3 aparece "se declara COORDENADOR" e `COORDINATOR` enviado a 1, 2 e 4; os processos 1 e 2 passam a mostrar coordenador = 3.

**Teste 3 — Retorno de processo com ID maior.** Inicie novamente o processo 4. *Esperado:* ele dispara eleição, nenhum ID superior responde, ele se declara coordenador e envia `COORDINATOR`; todos passam a mostrar coordenador = 4, e o 3 volta a seguidor.

**Teste 4 (extra) — Eleição manual.** Em qualquer processo, use a opção 4: o coordenador (maior ID ativo) permanece o mesmo.

**Teste 5 (extra) — Retorno de ID menor.** Derrube o processo 1 e reinicie: ele entra, recebe `OK` de superiores e passa a seguir o coordenador existente.

## 9. Roteiro de demonstração (≈10 min, rede real)

1. **Preparação (antes):** 4 máquinas na mesma rede, IPs anotados, firewall liberado, projeto compilado, configs ajustadas. Arrume os 4 terminais lado a lado.
2. **Apresentar a arquitetura (1 min):** 4 processos, IDs 1–4, TCP porta 5000; mostrar um `maquinaN.properties`.
3. **Subir 1, 2 e 3 (1 min):** mostrar que elegem o **3** (opção 1). Observar o 4 como SUSPEITO/DESCONHECIDO. Mostrar `ELECTION`/`OK`/`COORDINATOR` no histórico (opção 3).
4. **Subir a máquina 4 (1 min):** ela assume; todas mostram coordenador **4**.
5. **Encerrar o coordenador (2 min):** `Ctrl+C` na máquina 4. Narrar o timeout e o estado SUSPEITO (não é prova de queda). Mostrar a eleição: `ELECTION` 1→2,3; 2→3; `OK`s; 3 se declara coordenador e envia `COORDINATOR`.
6. **Retorno do maior ID (2 min):** reiniciar a máquina 4; mostrar que ela inicia eleição, vence e anuncia `COORDINATOR` a todos.
7. **Encerramento (1 min):** abrir `logs/processo-N.log` como evidência (remetente, destinatário, tipo, horário). Opcional: eleição manual (opção 4).

## 10. Parâmetros de tempo

Aumente `timeout.ms`/`connect.timeout.ms` em redes lentas ou Wi-Fi instável (evita falsos suspeitos). Mantenha `coordinator.timeout.ms` maior que o tempo de uma eleição completa dos processos superiores.

## 11. Problemas comuns

| Mensagem | Causa e solução |
|---|---|
| `Uso: java -cp out bully.Main <arquivo...>` | Faltou o arquivo `.properties` no final do comando. |
| `Could not find or load main class bully.Main` | Ainda não compilou, ou está em outra pasta. Rode da pasta que contém `out`. |
| `NoSuchFileException: config\...` | O arquivo de configuração não existe nesse caminho. |
| `error: no source files` (javac) | A pasta `src` não está na pasta atual. Use o `javac -d out -sourcepath src src/bully/Main.java` na pasta certa. |
| `javac` não reconhecido | Só há JRE instalado. Instale um JDK 17+ e abra novo terminal. |
| `Nao foi possivel abrir a porta` | Outro programa (ou outro processo seu) já usa essa porta. Feche-o ou troque a porta. |
| Todos aparecem como SUSPEITO (rede real) | IP errado no `peer.N`, firewall bloqueando ou máquinas em redes diferentes. |

## Exemplo: seis processos em duas máquinas

A pasta `config/duas-maquinas/` contém seis configurações prontas: IDs 1–3 na máquina A (`192.168.0.11`, portas 5001–5003) e IDs 4–6 na máquina B (`192.168.0.12`, portas 5004–5006). **Troque os IPs de exemplo pelos endereços reais** nas seis configurações antes de executar. Cada arquivo lista os seis participantes; mantenha essa lista igual em todos.

Em cada máquina, abra três terminais na pasta do projeto. Na máquina A rode:

```
java -cp out bully.Main config/duas-maquinas/processo1.properties
java -cp out bully.Main config/duas-maquinas/processo2.properties
java -cp out bully.Main config/duas-maquinas/processo3.properties
```

Na máquina B rode `processo4.properties`, `processo5.properties` e `processo6.properties`. Libere no firewall TCP as portas 5001 a 5006. Com os seis processos ativos, o ID 6 deve ser eleito coordenador. Compile primeiro conforme a seção 3.
