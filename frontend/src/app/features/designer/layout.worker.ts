import { computeLayout, LayoutInput } from './layout';

addEventListener('message', (event: MessageEvent<LayoutInput>) =>
  postMessage(computeLayout(event.data)),
);
