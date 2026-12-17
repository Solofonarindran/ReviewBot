# ReviewBot : front

React + TypeScript + Vite + Tailwind. Les adresses sont de la forme `/#/reviews/3` (HashRouter).

- `npm run dev` : serveur de développement sur le port 5173, qui renvoie `/api` vers Spring Boot (port 8080)
- `npm test` : tests Vitest
- `npm run build` : compile TypeScript puis construit `dist/`

Dans le build Maven (`mvn clean verify`), le plugin frontend lance `npm ci`, les tests puis le build ;
le résultat est copié dans `static/` du JAR, servi par Spring Boot avec l'API.
