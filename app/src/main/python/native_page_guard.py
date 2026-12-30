"""Import compatibility for the bundled Chaquopy wheels on large-page Android."""

import sys


class _PageGuard:
    # requirements-common.imy: 4 KiB PT_LOAD segments, or direct dependencies
    # on libxml2/libxslt/libexslt (lxml) and libfreetype (Pillow).
    blocked = frozenset({
        'numpy', 'pandas', 'regex', 'cryptography.hazmat.bindings._rust',
        'lxml.etree', 'lxml.objectify', 'PIL._imagingft',
        # Direct imports of shared libraries, including NumPy's BLAS runtime.
        'chaquopy.lib.libopenblas', 'chaquopy.lib.libgfortran',
        'chaquopy.lib.libxml2', 'chaquopy.lib.libxslt', 'chaquopy.lib.libexslt',
        'chaquopy.lib.libfreetype',
    })

    def find_spec(self, fullname, path=None, target=None):
        if fullname in self.blocked:
            raise ImportError(f'{fullname}: {self.message}', name=fullname)
        return None


_guard = _PageGuard()


def install(message):
    # Shared interpreter: cover indirect imports and importlib, once per process.
    _guard.message = message
    if _guard not in sys.meta_path:
        sys.meta_path.insert(0, _guard)
