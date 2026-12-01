# <div align="center"> Relatório - Equipe Malcheirosos</div>

## 1. Integrantes do Grupo

<div align="center">

| Membro                              | Matrícula | GitHub                                               |
| :---------------------------------- | :-------: | :--------------------------------------------------- |
| Amanda Cruz Lima                    | 231027023 | [@mandicrz](https://github.com/mandicrz)             |
| Davi Marques do Egito Coelho        | 231030421 | [@daviegito](https://github.com/daviegito)           |
| Ludmila Aysha Oliveira Nune         | 231026750 | [@ludmilaaysha](https://github.com/ludmilaaysha)     |
| Othavio Araujo Bolzan               | 231039150 | [@bolzanMGB](https://github.com/bolzanMGB)           |
| Rafael Welz Schadt                  | 231011800 | [@RafaelSchadt](https://github.com/RafaelSchadt)     |
| Rodrigo Ferreira do Amaral          | 231011810 | [@rodrigoFAmaral](https://github.com/rodrigoFAmaral) |
| Yan Matheus Santa Brigida de Aguiar | 231038303 | [@Yanmatheus0812](https://github.com/Yanmatheus0812) |

<div align="center"> Tabela 1 </div>

</div>

## 1. Visão geral da arquitetura

### 1. Antes (legado):

O sistema era quase todo aglutinado em uma única classe chamada `SistemaCompras`, que por sua vez fazia todas as operações com um único método gigante chamado `fecharRodada()`. Com ele a classe agrupava as listas, cotava os mercados, escolhia o vencedor, comprava, dividia e salvava. Ela usava `double` para dinheiro, campos públicos, estado estático (`contador`) e `null` como sinal. Também não validava nenhuma entrada e engolia exceções com `catch (Throwable)`. Já `PedidoRepositorioJdbc` concatenava dados no SQL (injeção de SQL) e deixava `Statement` e `ResultSet` abertos. Por fim, `Pedido` e `ResultadoRodada` eram mutáveis e entregavam suas coleções internas direto para quem chamava.

<div align="center">

<img src="assets/diagrama-legado.png" alt="Diagrama do sistema legado" width="800">

<div align="center"> Figura 1 </div>

</div>

## 2. Code smells e refatorações

<div align="center">

| #     | Smell encontrado (nome do catálogo)                                                     | Onde estava                                                                                                                                                                                               | Refatoração candidata (nome)                                                                                                                        | Teste que protegerá                                                                        | Commit                                     |
| ----- | --------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------ | ------------------------------------------ |
| SM-01 | Método longo (`Long Method`)                                                            | `SistemaCompras.fecharRodada()` (`src/main/java/supercompras/SistemaCompras.java:31-118`)                                                                                                                 | Extrair métodos/coordenadores para lote, cotação, compra, fracionamento e persistência (`Extract Method`); preservar um método-orquestrador curto   | `SistemaComprasCaracterizacaoTest`, `ContratoApiTest` (e futuramente RN-03 a RN-10)        | `704b55e`, `4e029ea`, `3f9d657`, `fbb595e` |
| SM-02 | Estado global (`Global State`)                                                          | `contador` estático em `SistemaCompras` (`src/main/java/supercompras/SistemaCompras.java:14`)                                                                                                             | Remover o estado estático não utilizado (`Remove Dead Code` / remoção de estado global)                                                             | `SistemaComprasCaracterizacaoTest`, `ContratoApiTest`                                      | `9fcaf74`                                  |
| SM-03 | Campos públicos (`Public Fields`)                                                       | `mercados`, `repo`, `listas` em `SistemaCompras` (`src/main/java/supercompras/SistemaCompras.java:11-13`) e campos públicos em `ResultadoRodada` (`src/main/java/supercompras/ResultadoRodada.java:8-11`) | Encapsular campos com `private final` e exposição controlada (`Encapsulate Field`)                                                                  | `SistemaComprasCaracterizacaoTest`, `ContratoApiTest`                                      | `0f1fc55`                                  |
| SM-04 | Classe de dados (`Data Class`)                                                          | `Pedido` (`src/main/java/supercompras/Pedido.java:7-35`) e `ResultadoRodada` (`src/main/java/supercompras/ResultadoRodada.java:7-15`)                                                                     | Tornar os objetos imutáveis e construir o estado em construtores/fábricas (`Encapsulate Record`, `Introduce Parameter Object`)                      | Pendente: imutabilidade das coleções e objetos devolvidos                                  | Pendente                                   |
| SM-05 | Exposição de representação interna (`Inappropriate Intimacy` / `Exposure of Internals`) | Getters e mapas mutáveis de `Pedido`, `ResultadoRodada` e listas internas de `SistemaCompras`                                                                                                             | Devolver cópias ou coleções imutáveis e proteger o estado interno (`Encapsulate Collection`, cópia defensiva)                                       | Pendente: ataques de mutação das coleções                                                  | Pendente                                   |
| SM-06 | Número em ponto flutuante para dinheiro (`Primitive Obsession`)                         | Uso de `double` e `BigDecimal.valueOf(double)` em `SistemaCompras` (`src/main/java/supercompras/SistemaCompras.java:47-50,59,88,98-108`)                                                                  | Substituir `double` por `BigDecimal` (`Replace Primitive with Object`); `HALF_UP` mantido do legado, `HALF_EVEN` na etapa 3.3                       | `SistemaComprasCaracterizacaoTest`, `ContratoApiTest` (e futuramente RN-05, RN-07 e RN-09) | `892c4b1`, `a1e7166`, `47436f4`            |
| SM-07 | Literais mágicos (`Magic Numbers`)                                                      | Limite `999999999` em `SistemaCompras` (`src/main/java/supercompras/SistemaCompras.java:47`) e arredondamentos aproximados em centavos (`:108-115`)                                                       | Extrair constantes ou tipos auxiliares com nomes do domínio (`Replace Magic Number with Symbolic Constant`)                                         | `SistemaComprasCaracterizacaoTest`, `ContratoApiTest` (e futuramente RN-05 e RN-09)        | `3789782`, `71b1a81`                       |
| SM-08 | Responsabilidades misturadas (`Large Class` / `God Object`)                             | `SistemaCompras` valida entradas, agrega lotes, cita mercados, calcula valores, cria pedidos e persiste dados (`src/main/java/supercompras/SistemaCompras.java:10-118`)                                   | Extrair classes responsáveis por lote, cotação, fracionamento e encerramento (`Extract Class`)                                                      | Pendente: caracterização antes da extração                                                 | Pendente                                   |
| SM-09 | Captura excessiva de erros (`Catch Throwable`)                                          | `catch (Throwable t)` em `SistemaCompras` (`src/main/java/supercompras/SistemaCompras.java:63-66`)                                                                                                        | Capturar somente `MercadoIndisponivelException` e `RuntimeException`; permitir a propagação de `Error` (`Replace Exception with Test`)              | Pendente: mercado hostil com `Error`                                                       | Pendente                                   |
| SM-10 | Exceções engolidas (`Ignored Error`)                                                    | Tratamentos vazios ou incompletos em compra/frete e persistência (`SistemaCompras.java:77-88`; `PedidoRepositorioJdbc.java:22-23,37-38,64-65`)                                                            | Propagar exceções com contexto ou tratar no nível adequado (`Replace Error-Code with Exception`, exceção com causa)                                 | Pendente: compra falha e falhas SQL                                                        | Pendente                                   |
| SM-11 | Logging inseguro/indevido (`Logging` incorreto)                                         | `System.out.println` em `SistemaCompras.java:23,64,78,86`; `printStackTrace()` em `SistemaCompras.java:78` e `PedidoRepositorioJdbc.java:23,38,65`                                                        | Usar `java.util.logging`, mensagens genéricas e sanitizadas, sem dados brutos (`Introduce Safe Logging`)                                            | Pendente: RN-02 e RN-11                                                                    | Pendente                                   |
| SM-12 | Injeção de SQL (`SQL Injection`)                                                        | Concatenação de dados em SQL em `PedidoRepositorioJdbc` (`src/main/java/supercompras/PedidoRepositorioJdbc.java:30-35,46,57`)                                                                             | Usar `PreparedStatement` com parâmetros e consultas explícitas (`Replace SQL by Parameterized Query`)                                               | Pendente: mercado/comprador com aspas e comandos SQL                                       | Pendente                                   |
| SM-13 | Vazamento de recursos (`Resource Leak`)                                                 | `Statement`, `PreparedStatement` e `ResultSet` não são fechados corretamente em `PedidoRepositorioJdbc`                                                                                                   | Fechar todos os recursos em `try-with-resources`, inclusive em caminhos de falha                                                                    | Pendente: falhas JDBC e verificação de recursos                                            | Pendente                                   |
| SM-14 | Tratamento de falhas de banco incompleto (`Incomplete Database Transaction`)            | `PedidoRepositorioJdbc.salvar()` não restaura o `autocommit`, não usa transação explícita e engole SQLExceptions (`src/main/java/supercompras/PedidoRepositorioJdbc.java:27-39`)                          | Usar transação, `try-with-resources`, restauração do `autocommit` e `PersistenciaException` com causa (`Extract Method`, `Encapsulate Transaction`) | Pendente: RN-12                                                                            | Pendente                                   |

<div align="center"> Tabela 2 </div>

</div>

## 3. TDD: regra por regra

<div align="center">

| Regra | Teste(s) que a especificam | Commit vermelho (`test:`) | Commit verde (`feat:`/`fix:`) | Refatoração posterior                                                                                                             |
| ----- | -------------------------- | ------------------------- | ----------------------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| RN-01 | `CompradorIdTest`          | `1b346ae`                 | `f4e83c1`                     | `482b64d` (`Replace Magic Number with Symbolic Constant` + `Decompose Conditional`: constantes de tamanho e checagem prévia O(1)) |
| RN-02 | `ListaComprasTest` (1ª metade; integração em `SistemaCompras` pendente) | `dbbfa27`, `1d72908`      | `345b879`, `a49c9ae`          | `76fa2c1` (`Replace Magic Number with Symbolic Constant` + `Extract Method`), `2cdbaa3` (`Extract Method` de cópia/validação + constantes de mensagem + asserção) |
| RN-03 |                            |                           |                               |                                                                                                                                   |
| RN-04 |                            |                           |                               |                                                                                                                                   |
| RN-05 |                            |                           |                               |                                                                                                                                   |
| RN-06 |                            |                           |                               |                                                                                                                                   |
| RN-07 |                            |                           |                               |                                                                                                                                   |
| RN-08 |                            |                           |                               |                                                                                                                                   |
| RN-09 |                            |                           |                               |                                                                                                                                   |
| RN-10 |                            |                           |                               |                                                                                                                                   |
| RN-11 |                            |                           |                               |                                                                                                                                   |
| RN-12 |                            |                           |                               |                                                                                                                                   |

<div align="center"> Tabela 3 </div>

</div>

## 4. Defesas: técnica, lugar, ataque e teste

<div align="center">

| Técnica defensiva               | Onde foi aplicada                                                                                         | Problema que evita                                                                                                                                                                                                               | Teste que ataca a defesa                                                                                                                                                                    | Custo / efeito colateral                                                                     |
| ------------------------------- | --------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------- |
| Barricada                       | `CompradorId.de(String)` / `ehValido(String)` (`CompradorId.java`) e `ListaCompras.de(Map, Consumer)` (`ListaCompras.java`) | Impede a entrada de `compradorId` (RN-01) e listas/SKUs/quantidades (RN-02) fora do padrão (quebras de linha/log injection, payloads de SQL injection, Unicode, maiúsculas, nulos e tamanhos inválidos) sem vazar dados brutos na exceção | `CompradorIdTest` (`rejeitaQuebrasDeLinhaInclusiveNoFinal`, `rejeitaTentativasDeSqlInjection`, `rejeitaDigitosELetrasDeOutrosAlfabetosUnicode`, `mensagemDeExcecaoNaoContemValorRejeitado`) e `ListaComprasTest` (`rejeitaSkuForaDoFormatoAscii`, `rejeitaQuantidadeNulaOuForaDoIntervalo`, `mensagemDeExcecaoNaoVazaSkuRejeitado`) | Custo mínimo: `Pattern` estático compilado uma única vez e alocação de tipos imutáveis pequenos |
| Fail fast / pré-condição        | `CompradorId.compareTo(CompradorId)` (`Objects.requireNonNull`)                                           | Falha imediatamente em caso de referência nula interna, evitando erro tardio                                                                                                                                                     | `CompradorIdTest`                                                                                                                                                                           | Verificação O(1) trivial                                                                     |
| Asserção                        | Construtores privados `CompradorId(String)` (`assert ehValido(valor)`) e `ListaCompras(Map)` (`assert itens != null && ...`) | Detecta violação de invariante interna com `-ea` caso algum caminho interno tente burlar a barricada                                                                                                                             | `CompradorIdTest` e `ListaComprasTest` (executados com `-ea`)                                                                                                                               | Sem custo sem `-ea`; checagem leve de invariante com `-ea`                                   |
| Exceção com contexto            |                                                                                                           |                                                                                                                                                                                                                                  |                                                                                                                                                                                             |                                                                                              |
| Cópia defensiva / imutabilidade | `ListaCompras.copiarEValidarEntradas(...)` + `Collections.unmodifiableMap` (`src/main/java/supercompras/ListaCompras.java`) | Garante que o que foi validado é exatamente o que foi guardado, bloqueando mutação posterior pelo chamador, alteração da coleção devolvida e ataques TOCTOU / `Map` malicioso (`size()` mentiroso ou mudança de valor na 2ª leitura) | `ListaComprasTest` (`alterarMapaOriginalDepoisDaCriacaoNaoAlteraListaGuardada`, `mapaDevolvidoPorItensEhImutavel`, `rejeitaMapaMaliciosoQueMenteNoSizeComMaisDeVinteEntradas`, `rejeitaMapaMaliciosoQueMenteNoSizeQuandoEstaVazio`, `mapaMaliciosoQueMudaValorNaSegundaLeituraNaoBurlaValidacao`) | Alocação de um `LinkedHashMap` de no máximo 20 entradas + wrapper imutável (O(n), n ≤ 20)    |
| `try-with-resources`            |                                                                                                           |                                                                                                                                                                                                                                  |                                                                                                                                                                                             |                                                                                              |
| Consulta parametrizada          |                                                                                                           |                                                                                                                                                                                                                                  |                                                                                                                                                                                             |                                                                                              |
| Log seguro                      |                                                                                                           |                                                                                                                                                                                                                                  |                                                                                                                                                                                             |                                                                                              |

<div align="center"> Tabela 4 </div>

</div>

## 5. Onde NÃO aplicamos defesa (e por quê)

_Defesa em excesso também é defeito. Cite pelo menos três lugares onde o grupo decidiu **não** validar ou **não** capturar algo, com a justificativa._

## 6. Decisões difíceis e divergências do grupo

_Pelo menos duas decisões em que houve discordância, as alternativas e o critério usado._

## 7. Limitações conhecidas

_O que o sistema ainda não protege. Honestidade vale ponto na defesa._

## 8. Quem fez o quê

<div align="center">

| Integrante                                       | Principais contribuições (commits, testes, partes do código)                                                                                                                                                                                                                                    |
| ------------------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [Rafael Schadt](https://github.com/RafaelSchadt) | Criação do repositório.                                                                                                                                                                                                                                                                         |
| [Othavio Bolzan](https://github.com/bolzanMGB)   | Clonagem do repositório template; Criação da readme; Refatoração Base — 2ª metade (etapa 1.5): migração de `double` para `BigDecimal` e remoção de números mágicos (`892c4b1`, `a1e7166`, `47436f4`, `3789782`, `71b1a81`).                                                                     |
| [Amanda Lima](https://github.com/mandicrz)       | Dublês de repositório (etapa 1.2): `RepositorioEmMemoria`, `RepositorioQueFalha`, `PedidosDeTeste` e os testes `RepositorioEmMemoriaTest` e `RepositorioQueFalhaTest`                                                                                                                           |
| [Ludmila Nune](https://github.com/ludmilaaysha)  | Dublês de mercado (etapa 1.2): `MercadoFalso` (mercado bem-comportado e configurável) e `MercadoHostil` (injeta falhas) e os testes `MercadoFalsoTest` e `MercadoHostilTest`                                                                                                                    |
| [Yan Aguiar](https://github.com/Yanmatheus0812)  | Refatoração Base — 1ª metade (etapa 1.5): remoção de estado estático `contador`, encapsulamento de campos públicos em `SistemaCompras` e `ResultadoRodada` e decomposição de `fecharRodada()` com `Extract Method`; Validação de comprador RN-01 (etapa 2.2): `CompradorId` e `CompradorIdTest`; Validação de lista RN-02 — 1ª metade (etapa 2.3): `ListaCompras` e `ListaComprasTest` com cópia defensiva TOCTOU (`dbbfa27`, `345b879`, `76fa2c1`, `1d72908`, `a49c9ae`, `2cdbaa3`). |

<div align="center"> Tabela 5 </div>

</div>
