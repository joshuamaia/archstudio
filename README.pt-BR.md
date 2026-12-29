# ArchStudio

**Desenhe uma arquitetura de software, encontre os problemas, provoque falhas sem risco e saiba quando uma decisão antiga deixou de valer. No seu computador, de graça.**

[English](README.md) · [Documentação](#documentação) · [Licença MIT](LICENSE)

![Editor de diagramas com uma arquitetura de e-commerce](docs/screenshots/designer-dark.png)

## O problema

Diagramas de arquitetura costumam ser só desenhos. Eles não sabem que uma fila não tem consumidor, que um banco é compartilhado por quatro serviços ou que um fornecedor lento pode parar o checkout. A equipe descobre em produção. As decisões por trás do diagrama também envelhecem em silêncio: o registro continua dizendo "uma instância" muito depois de alguém ter criado mais duas.

O ArchStudio trata o diagrama como um modelo. As mesmas caixas e setas alimentam um analisador, uma pontuação, um simulador de falhas, um plano de capacidade, uma estimativa de custos e a revisão das decisões passadas. Os resultados vêm de regras e fórmulas que você pode ler, e o mesmo diagrama sempre dá a mesma resposta.

## O que ele faz

| | |
|---|---|
| **Diagrama** | 67 tipos de componente, arrastar e soltar, grupos, alinhamento, organização automática, desfazer, atalhos, salvamento automático, dependências e caminho crítico. Uma lista faz o mesmo pelo teclado |
| **Análise** | 40 regras sobre estrutura, resiliência, segurança, dados, mensageria, observabilidade e desempenho, com a evidência e uma recomendação |
| **Pontuação** | Oito dimensões, pesos ajustáveis e quanto do modelo pôde ser verificado |
| **Simulação** | 18 tipos de evento, como falhas, picos, partições de rede e perda de zonas, exibidos no diagrama segundo a segundo |
| **Resilience Studio** | Dependências e pontos únicos de falha, 13 falhas prontas, raio de impacto, 15 mecanismos para ligar e desligar, e a mesma falha em dois projetos lado a lado |
| **Capacidade** | Fórmulas de filas, primeiro gargalo, limite sustentável, crescimento de rede e armazenamento |
| **Custos** | Custo mensal e projeção a partir dos preços que você digita |
| **Versões** | Versões imutáveis, comparação de estrutura, pontuação, risco e custo, e restauração |
| **Decisões** | Registros de decisão ligados a componentes, tecnologias e fluxos, com histórico e Markdown |
| **Decision Intelligence** | Condições que pedem revisão, alertas com evidência, simulações como evidência, divergência e matriz de rastreabilidade |
| **Assistente** | Perguntas, rascunhos de decisão e sugestões de gatilhos, opcionais, com um modelo de linguagem que roda no seu computador |
| **Código** | Importa e exporta JSON; exporta Mermaid, PlantUML, Markdown, SVG e PNG |

São 12 modelos para começar, 3 exemplos errados de propósito e 6 demonstrações com decisões e simulações. A interface tem português e inglês, com tema claro e escuro.

## Um passeio

**Um banco para por 20 segundos.** A falha sobe do banco para o checkout e para o gateway. O catálogo continua funcionando, e o modelo estima 98,26% de disponibilidade naquele minuto.

![Simulação da queda de um banco](docs/screenshots/simulation.png)

**Até onde vai uma falha?** Um banco compartilhado para e leva a loja junto. A página mostra o caminho, quem foi afetado e o que teria contido a falha.

![Um banco compartilhado para e a falha se espalha](docs/screenshots/resilience-failure.png)

**Os mecanismos ajudariam?** A mesma falha, o mesmo tráfego e a mesma semente, sem e com eles: 59% e 91,8% das requisições respondidas na simulação.

![Comparação de um projeto sem e com mecanismos](docs/screenshots/resilience-comparison.png)

**A decisão ainda vale?** O registro diz uma instância. O diagrama diz três. O alerta mostra a regra, o valor encontrado e a versão para a qual a decisão foi tomada. Quem decide o que fazer é uma pessoa.

![Alerta de revisão com a evidência](docs/screenshots/governance-alerts.png)

**O que está errado e por quê.** Cada achado diz o que foi encontrado, onde, e por qual regra.

![Análise com achados](docs/screenshots/analysis.png)

**A mudança ajudou?** Duas versões lado a lado.

![Comparação de duas versões](docs/screenshots/versions.png)

<details>
<summary><strong>Mais telas</strong></summary>

| | |
|---|---|
| ![Dependências](docs/screenshots/resilience-dependencies.png) Dependências e indicadores | ![Raio de impacto](docs/screenshots/resilience-impact.png) Raio de impacto e recomendações |
| ![Mecanismos](docs/screenshots/resilience-mechanisms.png) Mecanismos | ![Governança](docs/screenshots/governance.png) Decision Intelligence |
| ![Rastreabilidade](docs/screenshots/governance-trace.png) Da decisão ao diagrama | ![Matriz](docs/screenshots/governance-matrix.png) Matriz de rastreabilidade |
| ![Divergência](docs/screenshots/governance-drift.png) Divergência | ![Demonstrações](docs/screenshots/demonstrations.png) Demonstrações |
| ![Visão geral](docs/screenshots/dashboard-pt-dark.png) Visão geral | ![Pontuação](docs/screenshots/score.png) Pontuação |
| ![Capacidade](docs/screenshots/capacity.png) Capacidade | ![Custos](docs/screenshots/costs.png) Custos |
| ![Decisões](docs/screenshots/decisions.png) Decisões | ![Assistente](docs/screenshots/advisor.png) Assistente, com resposta do qwen3:8b em um notebook |
| ![Código](docs/screenshots/code.png) Arquitetura como código | ![Celular](docs/screenshots/mobile.png) Celular |

</details>

## Como executar

Você precisa do Docker com Compose. No Windows existe uma [opção gratuita para qualquer empresa](docs/development.md#docker-on-windows-for-free).

```bash
docker compose up --build
```

Abra **http://localhost:8090**. Três projetos de exemplo já estarão lá. A primeira construção baixa as dependências e leva alguns minutos.

| Para | Faça |
|---|---|
| Parar | `docker compose down` |
| Parar e apagar os dados | `docker compose down -v` |
| Mudar porta, senha ou exemplos | Copie `.env.example` para `.env` e edite |
| Fazer cópia de segurança | `docker compose exec -T postgres pg_dump -U archstudio archstudio > backup.sql` |

Se a construção falhar com erros de certificado, um antivírus ou proxy está inspecionando suas conexões: [como resolver](docs/development.md#antivirus-or-company-proxy-that-inspects-tls).

> [!IMPORTANT]
> O ArchStudio é para uma pessoa e não tem login. Ele só responde no seu computador. Leia [segurança](docs/security.md) antes de mudar isso.

### Requisitos

| | Sem IA | Com `qwen3:8b` |
|---|---|---|
| Memória do ArchStudio | 470 MB parado, 1,2 GB após uso intenso | a mesma |
| Memória do modelo | | cerca de 6 GB, na GPU ou na RAM |
| Imagens em disco | cerca de 1 GB | mais 5,2 GB do modelo |

Valores medidos, exceto a RAM para o modelo sem GPU, que é uma estimativa. Um computador com 8 GB deve bastar sem IA, mas isso não foi testado.

### IA opcional

Instale o [Ollama](https://ollama.com) e baixe o modelo:

```bash
ollama pull qwen3:8b
```

Coloque `ARCHSTUDIO_AI_ENABLED=true` no `.env` e execute `docker compose up -d`. Sem GPU, prefira `qwen3:4b`. Ollama no Docker, configurações e limites estão em [IA local](docs/ai/README.md).

## Experimente

1. Abra **Legacy Orders**, uma arquitetura com problemas propositais. Em **Análise**, abra um achado e siga a recomendação.
2. Em **Versões**, compare "As found" com "First improvements". A pontuação vai de 51,2 para 84.
3. Abra **Aurora Store**, vá em **Simulação**, pare o "Orders DB" e execute.
4. Em **Capacidade**, aumente as requisições por segundo até algo ficar vermelho. A página diz o que satura primeiro.
5. Em **Modelos**, crie a **Demo 2**. Em **Resilience Studio → Simulador de falhas**, escolha "Banco de dados indisponível", execute, aplique as recomendações virtualmente e compare.
6. Crie a **Demo 1**, mude as instâncias da "Core application" para 2 e salve. **Decision Intelligence → Revisões** pergunta sobre a decisão de manter uma só.
7. Crie a **Demo 6**. A decisão promete que os pagamentos sobrevivem sem as notificações, e a simulação discorda. Adicione um fallback, execute de novo, e o alerta se encerra.
8. Em **Código**, copie o texto Mermaid para um README como este.

## Como foi construído

```mermaid
flowchart LR
  person([Pessoa]) --> nginx["nginx<br/>Angular 21"]
  nginx -->|"REST, server-sent events"| api
  subgraph api ["Spring Boot 4 · Java 25"]
    designer[Diagrama] --> model((Modelo))
    model --> analysis[Análise] --> score[Pontuação]
    model --> simulation[Simulação] --> resilience[Resiliência]
    model --> governance[Governança]
    decisions[Decisões] --> governance
    simulation -->|evidência| governance
    model --> capacity[Capacidade]
    model --> cost[Custos]
  end
  api --> db[(PostgreSQL 18)]
  api -.->|opcional| ollama[Ollama]
```

Um monólito modular: um pacote por capacidade de negócio, domínio sem frameworks e testes que falham quando um módulo ultrapassa os limites. Mais em [arquitetura](docs/architecture/README.md) e [diagramas](docs/diagrams/README.md).

| | |
|---|---|
| **Frontend** | Angular 21 com signals e sem zone.js, TypeScript, RxJS, PrimeNG, Foblex Flow, ECharts, SCSS |
| **Backend** | Java 25, Spring Boot 4.2, Spring Data JPA, Flyway, MapStruct, Spring AI, springdoc |
| **Dados e IA** | PostgreSQL 18, Ollama com Qwen3 |
| **Qualidade** | JUnit, ArchUnit, Testcontainers, Vitest, Playwright, axe-core, ESLint, Prettier, Trivy |

```
backend/          aplicação Java, um pacote por módulo
frontend/         aplicação Angular e testes no navegador
infrastructure/   nginx e certificados para construir as imagens
scripts/          testes, medições, capturas de tela e páginas de referência
docs/             documentação, em inglês
```

## Testes

Resultados de 29/12/2026 no Windows 11 com Docker Desktop:

| | Passaram | Falharam |
|---|---|---|
| Backend, unidade e arquitetura | 221 | 0 |
| Backend, integração com PostgreSQL | 42 | 0 |
| Backend, com um `qwen3:8b` real | 3 | 0 |
| Frontend, unidade | 64 | 0 |
| Navegador, fluxos principais | 28 | 0 |
| Acessibilidade: 26 páginas, 2 temas, 2 larguras | 26 | 0 |

- **Cobertura:** regras de domínio e casos de uso, 96,0% das linhas. Backend inteiro, 94,7%. Testes de unidade do frontend, 67,8% das linhas dos arquivos que eles carregam; as páginas são cobertas pelos testes no navegador, que não entram nesse número.
- **Acessibilidade:** o axe-core não encontrou violação das regras WCAG 2.2 A e AA que ele consegue verificar. Ferramentas automáticas acham só parte dos problemas, e ninguém testou ainda com leitor de tela.
- **Integração contínua:** o workflow está escrito, mas ainda não rodou no GitHub. Os comandos dele passaram localmente, exceto o CodeQL, que só roda lá.

Como executar: [desenvolvimento](docs/development.md#tests).

## Desempenho

Mediana, passando pelo nginx, em um notebook com Core i9:

| | 20 componentes | 300 componentes |
|---|---|---|
| Análise e pontuação | 28 ms | 223 ms |
| Simulação de 60 segundos | 54 ms | 332 ms |
| Comparação da mesma falha em dois projetos | 35 ms | 307 ms |
| Avaliação de 20 decisões | 22 ms | 49 ms |
| Início do backend | 8 s | |

Método, memória e velocidade da IA: [medições](docs/measurements.md).

## Documentação

| | |
|---|---|
| [Arquitetura](docs/architecture/README.md) · [diagramas](docs/diagrams/README.md) · [decisões](docs/adr/README.md) | Como foi construído e por quê |
| [Motor de análise e pontuação](docs/analysis-rules/README.md) · [as 40 regras](docs/analysis-rules/rules.md) | Algoritmos, fórmulas, critérios |
| [Resilience Studio](docs/resilience/README.md) | Algoritmos de dependência, indicadores, raio de impacto, mecanismos |
| [Decision Intelligence](docs/governance/README.md) | Gatilhos e como configurá-los, divergência, evidências, exemplos |
| [Simulação](docs/simulation/README.md) · [capacidade](docs/capacity.md) · [custos](docs/costs.md) | Fórmulas e premissas |
| [Componentes e modelos](docs/catalog.md) · [API HTTP](docs/api.md) | Referência. Swagger UI: http://localhost:8090/swagger-ui/index.html |
| [IA local](docs/ai/README.md) · [segurança](docs/security.md) · [medições](docs/measurements.md) | Operação |
| [Desenvolvimento](docs/development.md) · [licenças](docs/licenses.md) | Contribuir e distribuir |

## Limitações

- Uma pessoa, sem login e sem colaboração em tempo real.
- Até 300 componentes e 1000 conexões por diagrama.
- A pontuação e os indicadores são heurísticas. Não são disponibilidade, SLA, MTTR nem MTBF. Capacidade e simulação são estimativas de modelos simplificados. Nenhuma substitui uma revisão ou um teste de carga.
- As decisões são comparadas com o diagrama, não com o sistema em execução, e ninguém é avisado fora da página.
- Não há preços de nuvem. Você os digita.
- Não há exportação em PDF. Use a impressão do navegador com o Markdown ou o SVG.
- No celular, a edição funciona pela lista. A área de desenho precisa de uma tela maior para ser confortável.
- O assistente erra, como qualquer modelo pequeno.

## Próximos passos

Importar arquivos do Docker Compose e do Kubernetes, regras escritas pela pessoa, percentis na simulação, comparação do diagrama com o sistema em execução e um teste com leitores de tela.

## Licença

[MIT](LICENSE). Antes de distribuir as imagens, ou de atualizar o PrimeNG, leia as [licenças das dependências](docs/licenses.md).
