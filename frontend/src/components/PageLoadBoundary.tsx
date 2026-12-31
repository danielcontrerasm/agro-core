import { Component } from 'react';
import type { ReactNode } from 'react';
import { Empty, Panel } from './ui';

/** Keeps the navigation available when the code of a page cannot be downloaded or the page fails. */
export default class PageLoadBoundary extends Component<{ page: string; children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidUpdate(previous: { page: string }) {
    if (this.state.failed && previous.page !== this.props.page) this.setState({ failed: false });
  }

  render() {
    if (!this.state.failed) return this.props.children;
    return <Panel><Empty title="No se pudo abrir esta página" description="Revisa tu conexión y vuelve a intentarlo."
      action={<button className="button secondary" onClick={() => window.location.reload()}>Reintentar</button>} /></Panel>;
  }
}
