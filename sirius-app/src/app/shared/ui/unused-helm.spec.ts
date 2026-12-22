/// <reference types="node" />
import {readdirSync, readFileSync} from 'node:fs';
import {join} from 'node:path';

const UI = 'src/app/shared/ui';

/** The spartan components `styles.css` hides from Tailwind: they have no style. */
function excluded(): string[] {
  const list = /@source not "\.\/app\/shared\/ui\/\{([^}]+)}"/.exec(readFileSync('src/styles.css', 'utf8'));
  return list ? list[1].split(',') : [];
}

describe('spartan components without styles', () => {
  it('are used by no code that has styles', () => {
    const names = excluded();
    expect(names.length).toBeGreaterThan(0);

    const users = readdirSync('src', {recursive: true, encoding: 'utf8'})
      .map(file => join('src', file))
      .filter(file => file.endsWith('.ts') && !names.some(name => file.startsWith(join(UI, name, '/'))))
      .flatMap(file => {
        const code = readFileSync(file, 'utf8');
        return names.filter(name => code.includes(`@spartan-ng/helm/${name}'`)).map(name => `${file}: ${name}`);
      });

    // A component listed here must be taken out of the `@source not` list of styles.css
    expect(users).toEqual([]);
  });
});
