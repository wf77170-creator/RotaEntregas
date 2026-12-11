# Rota de Entregas — versão de teste

Protótipo Android em Kotlin e Jetpack Compose, com as etapas 1 a 3:

- Cadastro, edição e exclusão de paradas, com nome, endereço e observações.
- Consulta de CEP pelo ViaCEP e preenchimento de rua, bairro, cidade e estado.
- Colagem de dados em uma parada ou importação de uma lista de endereços.
- Mapa OpenStreetMap, localização do celular e marcador de moto.
- Sugestão de ordem pelo OSRM, distância e tempo estimados.
- Reordenação manual das paradas com recálculo da rota.
- Estimativa de combustível baseada no consumo do veículo e no preço por litro informados.

## Executar

Abra a pasta `RotaEntregas` no Android Studio, aguarde a sincronização do Gradle e execute em um celular Android. O aplicativo precisa de internet para consultar CEPs, carregar o mapa e otimizar rotas; conceda também a permissão de localização.

Para gerar o APK de teste, use **Build > Build Bundle(s) / APK(s) > Build APK(s)** no Android Studio.

## Privacidade e limitações

As paradas são guardadas localmente no aparelho. A consulta de CEP envia o CEP ao ViaCEP. Na primeira otimização, o aplicativo pede consentimento para enviar os endereços ao Nominatim e as coordenadas dos pontos, incluindo a localização atual, ao serviço público OSRM. O mapa usa dados do OpenStreetMap. Não use endereços reais sem avaliar as políticas desses serviços e obter as autorizações necessárias.

Esta versão é um protótipo: usa serviços públicos sem garantia de disponibilidade, não considera trânsito em tempo real e ainda não oferece navegação curva a curva. O perfil de roteamento do OSRM é para direção em vias, não uma navegação específica para motocicletas.
