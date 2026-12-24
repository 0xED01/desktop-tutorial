"""Picks the episode: EP=ep1 (default) or EP=ep2."""
import os,importlib
globals().update({k:v for k,v in vars(importlib.import_module(os.environ.get('EP','ep1'))).items() if not k.startswith('__')})
