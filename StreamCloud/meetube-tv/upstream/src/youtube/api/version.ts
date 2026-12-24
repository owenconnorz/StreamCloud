/** The TV client version embedded in the generated page. */
export function appVersion(): string {
    return document.documentElement.getAttribute('data-version') || '';
}
